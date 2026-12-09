package systems.grebe.devtools.mcp.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

import io.modelcontextprotocol.spec.McpError;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tools.jackson.databind.json.JsonMapper;

class EventWebhooksTest {

    static final String URL = "https://hooks.example.com/in";
    static final String SECRET = "whsec_" + Base64.getEncoder().encodeToString(new byte[32]);
    static final JsonMapper JSON = JsonMapper.builder().build();

    record Sent(URI url, Map<String, String> headers, Map<String, Object> body, byte[] raw) {
    }

    /** Antwortet auf die Challenge und sonst mit {@link #status}. */
    static class FakeSender extends WebhookSender {
        final List<Sent> sent = new ArrayList<>();
        Function<Map<String, Object>, Response> answer = body -> new Response(200, "");
        int status = 200;

        @Override
        @SuppressWarnings("unchecked")
        public Response post(URI url, Map<String, String> headers, byte[] raw) throws IOException {
            Map<String, Object> body = JSON.readValue(raw, Map.class);
            sent.add(new Sent(url, headers, body, raw));
            if ("verification".equals(body.get("type"))) {
                return new Response(200, JSON.writeValueAsString(Map.of("challenge", body.get("challenge"))));
            }
            return new Response(status, "");
        }

        List<Sent> events() {
            return sent.stream().filter(s -> s.body().containsKey("eventId")).toList();
        }
    }

    @TempDir
    Path dir;

    final EventServiceTest.Fake source = new EventServiceTest.Fake();
    final EventService events = new EventService(List.of(source), null, null, Duration.ZERO, () -> true);
    final FakeSender sender = new FakeSender();
    String principal = "token:abc";

    EventWebhooks webhooks() {
        return new EventWebhooks(events, sender, () -> principal, dir.resolve("hooks.json"), s -> "enc:" + s,
                s -> s.substring(4));
    }

    static Map<String, Object> subscribe(String url, String secret) {
        Map<String, Object> p = new HashMap<>(Map.of("name", "pipeline.finished", "arguments", Map.of(),
                "delivery", Map.of("mode", "webhook", "url", url, "secret", secret)));
        return p;
    }

    @Test
    void subscribeVerifiesEndpointAndDeliversSignedEvents() {
        EventWebhooks hooks = webhooks();
        Map<String, Object> r = hooks.subscribe(subscribe(URL, SECRET));
        assertThat((String) r.get("id")).startsWith("sub_");
        assertThat(r).containsEntry("truncated", false).containsKey("refreshBefore");
        assertThat(sender.sent).hasSize(1);
        assertThat(sender.sent.getFirst().body()).containsEntry("type", "verification");

        source.add("9:failed");
        hooks.tick();
        Sent event = sender.events().getFirst();
        assertThat(event.body()).containsEntry("eventId", "9:failed").containsEntry("name", "pipeline.finished")
                .containsKeys("timestamp", "data", "cursor");
        assertThat(event.headers()).containsEntry("X-MCP-Subscription-Id", (String) r.get("id"));
        String id = event.headers().get("webhook-id");
        assertThat(id).matches("[A-Za-z0-9_-]+");
        assertThat(event.headers().get("webhook-signature")).isEqualTo(EventWebhooks.signature(SECRET, id,
                event.headers().get("webhook-timestamp"), event.raw()));

        hooks.tick(); // nichts Neues: nichts doppelt
        assertThat(sender.events()).hasSize(1);
    }

    @Test
    void failedDeliveryIsRetriedWithTheSameMessageId() {
        EventWebhooks hooks = webhooks();
        hooks.subscribe(subscribe(URL, SECRET));
        source.add("a");
        sender.status = 503;
        hooks.tick();
        EventWebhooks.Webhook w = hooks.snapshot().values().iterator().next();
        assertThat(w.lastError).isEqualTo("http_5xx");
        assertThat(w.failedSince).isNotNull();

        sender.status = 200;
        w.retryAt = null; // Wartezeit überspringen
        hooks.tick();
        assertThat(sender.events()).hasSize(2);
        assertThat(sender.events().get(1).headers().get("webhook-id"))
                .isEqualTo(sender.events().get(0).headers().get("webhook-id"));
        assertThat(w.lastError).isNull();
    }

    @Test
    void longFailureSuspendsUntilRenewed() {
        EventWebhooks hooks = webhooks();
        hooks.subscribe(subscribe(URL, SECRET));
        source.add("a");
        sender.status = 500;
        EventWebhooks.Webhook w = hooks.snapshot().values().iterator().next();
        w.failedSince = Instant.now().minus(Duration.ofHours(1));
        hooks.tick();
        assertThat(w.active).isFalse();

        assertThat(hooks.subscribe(subscribe(URL, SECRET)).get("deliveryStatus").toString())
                .contains("active=true");
    }

    @Test
    void goneEndsTheSubscription() {
        EventWebhooks hooks = webhooks();
        hooks.subscribe(subscribe(URL, SECRET));
        source.add("a");
        sender.status = 410;
        hooks.tick();
        assertThat(hooks.snapshot()).isEmpty();
    }

    @Test
    void changedTokenTerminatesWithForbidden() {
        EventWebhooks hooks = webhooks();
        hooks.subscribe(subscribe(URL, SECRET));
        principal = "token:neu";
        hooks.tick();
        assertThat(hooks.snapshot()).isEmpty();
        assertThat(sender.sent.getLast().body()).containsEntry("type", "terminated");
        assertThat(sender.sent.getLast().body().get("error").toString()).contains("-32024");
    }

    @Test
    void subscriptionsSurviveARestartWithEncryptedSecret() throws Exception {
        EventWebhooks hooks = webhooks();
        String id = (String) hooks.subscribe(subscribe(URL, SECRET)).get("id");
        String stored = java.nio.file.Files.readString(dir.resolve("hooks.json"));
        assertThat(stored).contains("enc:" + SECRET).doesNotContain("\"" + SECRET + "\"");

        EventWebhooks restarted = webhooks();
        assertThat(restarted.snapshot()).containsKey(id);
        source.add("b");
        restarted.tick();
        assertThat(sender.events()).extracting(s -> s.body().get("eventId")).containsExactly("b");
    }

    @Test
    void rejectsInvalidRequests() {
        EventWebhooks hooks = webhooks();
        assertThatThrownBy(() -> hooks.subscribe(subscribe("http://hooks.example.com/in", SECRET)))
                .isInstanceOf(McpError.class).hasMessageContaining("https");
        assertThatThrownBy(() -> hooks.subscribe(subscribe(URL, "whsec_" + Base64.getEncoder()
                .encodeToString(new byte[8])))).isInstanceOf(McpError.class).hasMessageContaining("secret");
        assertThatThrownBy(() -> hooks.unsubscribe(subscribe(URL, SECRET)))
                .isInstanceOfSatisfying(McpError.class,
                        e -> assertThat(e.getJsonRpcError().code()).isEqualTo(EventService.NOT_FOUND));
        principal = null;
        assertThatThrownBy(() -> hooks.subscribe(subscribe(URL, SECRET)))
                .isInstanceOfSatisfying(McpError.class,
                        e -> assertThat(e.getJsonRpcError().code()).isEqualTo(EventService.FORBIDDEN));
    }

    @Test
    void failedChallengeIsCallbackEndpointError() {
        FakeSender wrong = new FakeSender() {
            @Override
            public Response post(URI url, Map<String, String> headers, byte[] raw) {
                return new Response(200, "{\"challenge\":\"falsch\"}");
            }
        };
        EventWebhooks hooks = new EventWebhooks(events, wrong, () -> principal, null, s -> s, s -> s);
        assertThatThrownBy(() -> hooks.subscribe(subscribe(URL, SECRET)))
                .isInstanceOfSatisfying(McpError.class, e -> {
                    assertThat(e.getJsonRpcError().code()).isEqualTo(EventService.CALLBACK_ENDPOINT_ERROR);
                    assertThat(e.getJsonRpcError().data().toString()).contains("challenge_failed");
                });
    }

    @Test
    void unsubscribeRemoves() {
        EventWebhooks hooks = webhooks();
        hooks.subscribe(subscribe(URL, SECRET));
        assertThat(hooks.unsubscribe(Map.of("name", "pipeline.finished", "arguments", Map.of(),
                "delivery", Map.of("url", URL)))).containsEntry("resultType", "complete");
        assertThat(hooks.snapshot()).isEmpty();
    }

    @Test
    void ttl() {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        assertThat(EventWebhooks.expiry(Map.of(), now)).isEqualTo(now.plus(EventWebhooks.DEFAULT_TTL));
        Map<String, Object> never = new HashMap<>();
        never.put("ttlMs", null);
        assertThat(EventWebhooks.expiry(never, now)).isNull();
        assertThat(EventWebhooks.expiry(Map.of("ttlMs", 1), now)).isEqualTo(now.plus(EventWebhooks.MIN_TTL));
        assertThat(EventWebhooks.signature(SECRET, "msg_1", "1", "{}".getBytes(StandardCharsets.UTF_8)))
                .startsWith("v1,");
    }
}
