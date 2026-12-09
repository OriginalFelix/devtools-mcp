package systems.grebe.devtools.mcp.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import io.modelcontextprotocol.spec.McpError;
import org.junit.jupiter.api.Test;
import reactor.core.Disposable;
import reactor.core.publisher.Mono;

class EventServiceTest {

    /** Quelle, deren Stand der Test vorgibt. */
    static final class Fake implements EventSource {
        final List<Occurrence> state = new ArrayList<>();
        int scans;

        public String name() { return "pipeline.finished"; }
        public String title() { return "t"; }
        public String description() { return "d"; }
        public String moduleId() { return "ci"; }
        public String tool() { return "ci_list"; }
        public Map<String, Object> inputSchema() { return EventSource.stringProperties(Map.of("branch", "b")); }
        public Map<String, Object> payloadSchema() { return Map.of("type", "object"); }
        public List<Occurrence> scan(Map<String, Object> arguments) { scans++; return List.copyOf(state); }

        void add(String id) { state.add(new Occurrence(id, Map.of("key", id))); }
    }

    final Fake source = new Fake();
    final EventService service = new EventService(List.of(source), null, null, Duration.ZERO, () -> false);

    Map<String, Object> poll(Object cursor, Map<String, Object> extra) {
        Map<String, Object> p = new HashMap<>(Map.of("name", "pipeline.finished", "arguments", Map.of()));
        p.put("cursor", cursor);
        p.putAll(extra);
        return service.poll(p);
    }

    @SuppressWarnings("unchecked")
    static List<String> ids(Map<String, Object> result) {
        return ((List<Map<String, Object>>) result.get("events")).stream().map(e -> (String) e.get("eventId")).toList();
    }

    @Test
    void sourceIsScannedAtMostOncePerIntervalAcrossPolls() {
        EventService throttled = new EventService(List.of(source), null, null, Duration.ofHours(1), () -> false);
        Map<String, Object> p = Map.of("name", "pipeline.finished", "arguments", Map.of());
        throttled.poll(p);
        throttled.poll(p);
        throttled.poll(p);
        assertThat(source.scans).isEqualTo(1);
        // andere Argumente sind ein eigenes Abo
        throttled.poll(Map.of("name", "pipeline.finished", "arguments", Map.of("branch", "main")));
        assertThat(source.scans).isEqualTo(2);
    }

    @Test
    void logsSurviveARestart(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) {
        java.nio.file.Path file = dir.resolve("events.json");
        EventService before = new EventService(List.of(source), null, file, Duration.ZERO, () -> false);
        Map<String, Object> base = before.poll(Map.of("name", "pipeline.finished", "arguments", Map.of()));
        source.add("x");
        before.poll(Map.of("name", "pipeline.finished", "arguments", Map.of()));

        // nach dem Neustart: alter Cursor gilt weiter, Verpasstes kommt nach, Bekanntes nicht doppelt
        source.add("y");
        EventService after = new EventService(List.of(source), null, file, Duration.ZERO, () -> false);
        Map<String, Object> r = after.poll(Map.of("name", "pipeline.finished", "arguments", Map.of(),
                "cursor", base.get("cursor")));
        assertThat(ids(r)).containsExactly("x", "y");
        assertThat(r).containsEntry("truncated", false);
    }

    @Test
    void webhookDeliveryIsListedOnlyWhenAvailable() {
        assertThat(service.list().get("events").toString()).doesNotContain("webhook");
        EventService withWebhooks = new EventService(List.of(source), null, null, Duration.ZERO, () -> true);
        assertThat(withWebhooks.list().get("events").toString()).contains("webhook");
    }

    @Test
    void listsTypesWithPollDelivery() {
        Map<String, Object> r = service.list();
        assertThat(r).containsEntry("resultType", "complete");
        assertThat(r.get("events").toString()).contains("name=pipeline.finished", "delivery=[poll, push]");
    }

    @Test
    void firstPollIsBaselineThenOnlyNewEventsFollow() {
        source.add("1:success");
        Map<String, Object> first = poll(null, Map.of());
        assertThat(ids(first)).isEmpty();
        assertThat(first).containsEntry("truncated", false).containsEntry("hasMore", false);

        source.add("2:failed");
        source.add("3:success");
        Map<String, Object> second = poll(first.get("cursor"), Map.of());
        assertThat(ids(second)).containsExactly("2:failed", "3:success");

        Map<String, Object> third = poll(second.get("cursor"), Map.of());
        assertThat(ids(third)).isEmpty();
        // alter Cursor liefert dasselbe noch einmal (Wiederholung nach Verbindungsabbruch)
        assertThat(ids(poll(first.get("cursor"), Map.of()))).containsExactly("2:failed", "3:success");
    }

    @Test
    void maxEventsPagesWithHasMore() {
        Map<String, Object> base = poll(null, Map.of());
        source.add("a");
        source.add("b");
        Map<String, Object> page = poll(base.get("cursor"), Map.of("maxEvents", 1));
        assertThat(ids(page)).containsExactly("a");
        assertThat(page).containsEntry("hasMore", true);
        assertThat(ids(poll(page.get("cursor"), Map.of()))).containsExactly("b");
    }

    @Test
    void foreignCursorIsTruncated() {
        poll(null, Map.of());
        Map<String, Object> r = poll("other-run:5", Map.of());
        assertThat(r).containsEntry("truncated", true);
        assertThat(ids(r)).isEmpty();
    }

    @Test
    void rejectsUnknownTypeAndArguments() {
        assertThatThrownBy(() -> service.poll(Map.of("name", "nope", "arguments", Map.of())))
                .isInstanceOfSatisfying(McpError.class,
                        e -> assertThat(e.getJsonRpcError().code()).isEqualTo(EventService.NOT_FOUND));
        assertThatThrownBy(() -> service.poll(Map.of("name", "pipeline.finished", "arguments", Map.of("x", "1"))))
                .isInstanceOf(McpError.class).hasMessageContaining("'x'");
    }

    @Test
    void pollEventsCarryNoOwnCursor() {
        Map<String, Object> base = poll(null, Map.of());
        source.add("a");
        assertThat(EventService.withoutEventCursors(poll(base.get("cursor"), Map.of())).get("events").toString())
                .contains("eventId=a").doesNotContain("cursor");
    }

    record Sent(String method, Map<Object, Object> params) {
    }

    @Test
    void streamSendsActiveThenEventsAndHeartbeatsUntilCancelled() throws Exception {
        List<Sent> sent = new CopyOnWriteArrayList<>();
        Disposable sub = service.stream((m, p) -> Mono.fromRunnable(() -> sent.add(new Sent(m, new HashMap<Object, Object>((Map<?, ?>) p)))),
                Map.of("name", "pipeline.finished", "arguments", Map.of(), "heartbeatMs", 50),
                Duration.ofMillis(50), 4).subscribe();
        await(() -> sent.size() >= 2); // active + mindestens ein Heartbeat
        assertThat(sent.get(0).method()).isEqualTo("notifications/events/active");
        assertThat(sent.get(0).params()).containsEntry("heartbeatMs", 50L).containsEntry("truncated", false);
        Object subscription = ((Map<?, ?>) sent.get(0).params().get("_meta")).get(EventService.SUBSCRIPTION_ID);
        assertThat(subscription).as("ID des events/stream-Requests").isEqualTo(4);
        assertThat(sent.get(1).method()).isEqualTo("notifications/events/heartbeat");

        source.add("7:failed");
        await(() -> sent.stream().anyMatch(s -> s.method().equals("notifications/events/event")));
        Sent event = sent.stream().filter(s -> s.method().equals("notifications/events/event")).findFirst().orElseThrow();
        assertThat(event.params()).containsEntry("eventId", "7:failed").containsKey("cursor");
        assertThat(((Map<?, ?>) event.params().get("_meta")).get(EventService.SUBSCRIPTION_ID)).isEqualTo(subscription);

        sub.dispose();
        int after = sent.size();
        Thread.sleep(200);
        assertThat(sent).hasSizeLessThanOrEqualTo(after + 1); // höchstens ein Tick war schon unterwegs
    }

    @Test
    void streamWithUnknownTypeFailsImmediately() {
        assertThatThrownBy(() -> service.stream((m, p) -> Mono.empty(), Map.of("name", "nope", "arguments", Map.of()),
                Duration.ofMillis(50), null).block(Duration.ofSeconds(5))).isInstanceOf(McpError.class);
    }

    static void await(java.util.function.BooleanSupplier condition) throws InterruptedException {
        long end = System.currentTimeMillis() + 5_000;
        while (!condition.getAsBoolean()) {
            assertThat(System.currentTimeMillis()).as("Zeitüberschreitung").isLessThan(end);
            Thread.sleep(10);
        }
    }
}
