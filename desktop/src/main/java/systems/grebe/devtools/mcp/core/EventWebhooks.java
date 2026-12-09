package systems.grebe.devtools.mcp.core;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import io.modelcontextprotocol.spec.McpError;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import systems.grebe.devtools.mcp.config.SettingsStore;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * Webhook-Zustellung der Events-Extension: {@code events/subscribe} (anlegen bzw. verlängern) und
 * {@code events/unsubscribe}. Der Server prüft den Endpunkt vor der ersten Zustellung (Challenge), schaut alle
 * {@link #TICK} nach neuen Ereignissen und POSTet sie signiert nach Standard Webhooks ({@code webhook-id},
 * {@code webhook-timestamp}, {@code webhook-signature}) über den {@link WebhookSender}.
 *
 * <p>Angemeldet ist, wer das Bearer-Token des Servers kennt – ohne Token gibt es keine Webhooks. Wird das Token geändert,
 * enden die Abos des alten mit {@code Forbidden}. Abos liegen in {@code event-webhooks.json} (Secret verschlüsselt mit
 * dem Schlüssel der Einstellungen) und überstehen einen Neustart.
 *
 * <p>Scheitert die Zustellung, bleibt der Cursor stehen und der nächste Durchlauf versucht es mit derselben
 * {@code webhook-id} erneut (wachsende Abstände); nach {@link #SUSPEND_AFTER} ohne Erfolg ist das Abo ausgesetzt
 * ({@code active: false}), bis der Client es erneuert. {@code 410} beendet das Abo, {@code 413} überspringt das Ereignis.
 */
@Component
public class EventWebhooks {

    static final String SUBSCRIBE = "events/subscribe";
    static final String UNSUBSCRIBE = "events/unsubscribe";
    static final Duration TICK = Duration.ofSeconds(15);
    static final Duration DEFAULT_TTL = Duration.ofHours(1);
    static final Duration MIN_TTL = Duration.ofMinutes(1);
    static final Duration MAX_TTL = Duration.ofDays(1);
    static final Duration SUSPEND_AFTER = Duration.ofMinutes(15);
    static final int MAX_WEBHOOKS = 100;

    private static final Logger LOG = LoggerFactory.getLogger(EventWebhooks.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Ein Abo. Schlüssel ist (principal, url, name, arguments) – unveränderlich; {@code id} leitet sich daraus ab.
     */
    static final class Webhook {
        final String id;
        final String principal;
        final String url;
        final String name;
        final Map<String, Object> arguments;
        String secret;
        Instant expires;
        String cursor;
        boolean active = true;
        Instant lastDeliveryAt;
        String lastError;
        Instant failedSince;
        Instant retryAt;
        int attempts;

        Webhook(String id, String principal, String url, String name, Map<String, Object> arguments) {
            this.id = id;
            this.principal = principal;
            this.url = url;
            this.name = name;
            this.arguments = arguments;
        }

        Map<String, Object> params() {
            return Map.of("name", name, "arguments", arguments);
        }
    }

    private final EventService events;
    private final WebhookSender sender;
    /** Angemeldetes Gegenüber; {@code null} ohne Token. */
    private final Supplier<String> principal;
    private final Path file;
    private final UnaryOperator<String> encrypt;
    private final UnaryOperator<String> decrypt;
    private final Map<String, Webhook> webhooks = new LinkedHashMap<>();
    /** Geprüfte Endpunkte je (principal, url). */
    private final Set<String> verified = ConcurrentHashMap.newKeySet();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("event-webhooks").factory());

    @Autowired
    public EventWebhooks(EventService events, LiveInstructionsTransport transport, SettingsStore store) {
        this(events, new WebhookSender(), () -> principalOf(store.server().authToken()),
                store.dir().resolve("event-webhooks.json"), store::encrypt, store::decrypt);
        transport.addRequestHandler(SUBSCRIBE, (exchange, params) -> Mono.<Object>fromCallable(() -> subscribe(params))
                .subscribeOn(Schedulers.boundedElastic()));
        transport.addRequestHandler(UNSUBSCRIBE, (exchange, params) -> Mono.<Object>fromCallable(
                () -> unsubscribe(params)).subscribeOn(Schedulers.boundedElastic()));
    }

    EventWebhooks(EventService events, WebhookSender sender, Supplier<String> principal, Path file,
                  UnaryOperator<String> encrypt, UnaryOperator<String> decrypt) {
        this.events = events;
        this.sender = sender;
        this.principal = principal;
        this.file = file;
        this.encrypt = encrypt;
        this.decrypt = decrypt;
        load();
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        scheduler.scheduleWithFixedDelay(this::tick, TICK.toMillis(), TICK.toMillis(), TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void stop() {
        scheduler.shutdownNow();
    }

    static String principalOf(String token) {
        return token == null || token.isEmpty() ? null : "token:" + sha256(token).substring(0, 16);
    }

    // ---------------------------------------------------------------- Requests

    Map<String, Object> subscribe(Object params) {
        String who = requirePrincipal();
        Map<?, ?> p = params instanceof Map<?, ?> m ? m : Map.of();
        EventService.Request request = events.parse(params);
        if (!(p.get("delivery") instanceof Map<?, ?> delivery) || !"webhook".equals(delivery.get("mode"))) {
            throw EventService.invalid("'delivery' muss {\"mode\": \"webhook\", \"url\": …, \"secret\": …} sein.");
        }
        String url = delivery.get("url") instanceof String u ? u : null;
        try {
            WebhookSender.checkUrl(url == null ? null : URI.create(url));
        } catch (IllegalArgumentException e) {
            throw EventService.invalid(e.getMessage());
        }
        String secret = delivery.get("secret") instanceof String s ? s : null;
        if (!validSecret(secret)) {
            throw EventService.invalid("'secret' muss whsec_ + Base64 von 24 bis 64 Zufallsbytes sein.");
        }
        Instant expires = expiry(p, Instant.now());
        String id = id(who, url, request);
        Webhook w;
        synchronized (webhooks) {
            w = webhooks.get(id);
            if (w == null && webhooks.size() >= MAX_WEBHOOKS) {
                throw McpError.builder(EventService.RESOURCE_EXHAUSTED).message("Zu viele Webhook-Abos.")
                        .data(Map.of("limit", "subscriptions", "max", MAX_WEBHOOKS)).build();
            }
        }
        verify(who, url, secret);
        String cursor = request.cursor() != null ? request.cursor()
                : (String) events.poll(request.withCursor(null)).get("cursor");
        synchronized (webhooks) {
            w = webhooks.computeIfAbsent(id, k -> new Webhook(k, who, url, request.source().name(), request.args()));
        }
        synchronized (w) { // nicht mitten in einer Zustellung
            if (w.cursor == null || request.cursor() != null) {
                w.cursor = cursor;
            }
            w.secret = secret;
            w.expires = expires;
            w.active = true; // Erneuern hebt eine Aussetzung auf
            w.failedSince = null;
            w.retryAt = null;
            w.attempts = 0;
        }
        save();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("resultType", "complete");
        result.put("id", w.id);
        result.put("refreshBefore", w.expires == null ? null : w.expires.toString());
        result.put("cursor", w.cursor);
        result.put("truncated", false);
        result.put("deliveryStatus", status(w));
        return result;
    }

    Map<String, Object> unsubscribe(Object params) {
        String who = requirePrincipal();
        Map<?, ?> p = params instanceof Map<?, ?> m ? m : Map.of();
        String url = p.get("delivery") instanceof Map<?, ?> d && d.get("url") instanceof String u ? u : null;
        if (url == null) {
            throw EventService.invalid("'delivery.url' fehlt.");
        }
        String id = id(who, url, events.parse(params));
        Webhook removed;
        synchronized (webhooks) {
            removed = webhooks.remove(id);
        }
        if (removed == null) {
            throw McpError.builder(EventService.NOT_FOUND).message("Kein solches Webhook-Abo.")
                    .data(Map.of("kind", "subscription")).build();
        }
        save();
        return Map.of("resultType", "complete");
    }

    private String requirePrincipal() {
        String who = principal.get();
        if (who == null || !events.webhooksAvailable()) {
            throw McpError.builder(EventService.FORBIDDEN).message("Webhooks brauchen ein Bearer-Token: in der "
                    + "DevTools-App unter Einstellungen → Server ein Token setzen und im Client hinterlegen.").build();
        }
        return who;
    }

    static boolean validSecret(String secret) {
        if (secret == null || !secret.startsWith("whsec_")) {
            return false;
        }
        try {
            int n = Base64.getDecoder().decode(secret.substring(6)).length;
            return n >= 24 && n <= 64;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /** Ablauf nach {@code ttlMs}: fehlt → Standard, {@code null} → nie, sonst auf {@link #MIN_TTL}…{@link #MAX_TTL}. */
    static Instant expiry(Map<?, ?> p, Instant now) {
        if (!p.containsKey("ttlMs")) {
            return now.plus(DEFAULT_TTL);
        }
        if (p.get("ttlMs") == null) {
            return null;
        }
        if (!(p.get("ttlMs") instanceof Number n)) {
            throw EventService.invalid("'ttlMs' muss eine Zahl oder null sein.");
        }
        return now.plusMillis(Math.clamp(n.longValue(), MIN_TTL.toMillis(), MAX_TTL.toMillis()));
    }

    static String id(String principal, String url, EventService.Request request) {
        return "sub_" + sha256(String.join("\n", principal, url, request.key())).substring(0, 16);
    }

    private static Map<String, Object> status(Webhook w) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("active", w.active);
        if (w.lastDeliveryAt != null) {
            s.put("lastDeliveryAt", w.lastDeliveryAt.toString());
        }
        s.put("lastError", w.lastError);
        if (w.failedSince != null) {
            s.put("failedSince", w.failedSince.toString());
        }
        return s;
    }

    /** Challenge an den Endpunkt; einmal je (principal, url), bis zum Neustart. */
    private void verify(String who, String url, String secret) {
        if (verified.contains(who + "\n" + url)) {
            return;
        }
        String challenge = HexFormat.of().formatHex(bytes(24));
        String reason;
        try {
            WebhookSender.Response r = send(url, secret, "msg_verification_" + HexFormat.of().formatHex(bytes(8)),
                    Map.of("type", "verification", "challenge", challenge), null);
            if (r.status() / 100 == 2) {
                Object echoed = JSON.readValue(r.body(), Map.class).get("challenge");
                if (echoed instanceof String s && MessageDigest.isEqual(s.getBytes(StandardCharsets.UTF_8),
                        challenge.getBytes(StandardCharsets.UTF_8))) {
                    verified.add(who + "\n" + url);
                    return;
                }
                reason = "challenge_failed";
            } else {
                reason = category(r.status());
            }
        } catch (WebhookSender.DeliveryException e) {
            reason = e.reason();
        } catch (IOException | RuntimeException e) {
            reason = "challenge_failed";
        }
        throw McpError.builder(EventService.CALLBACK_ENDPOINT_ERROR)
                .message("Webhook-Endpunkt nicht bestätigt (" + reason + ").").data(Map.of("reason", reason)).build();
    }

    // ---------------------------------------------------------------- Zustellung

    /** Ein Durchlauf über alle Abos. */
    void tick() {
        List<Webhook> due;
        Instant now = Instant.now();
        boolean changed = false;
        synchronized (webhooks) {
            changed |= webhooks.values().removeIf(w -> w.expires != null && now.isAfter(w.expires));
            due = webhooks.values().stream()
                    .filter(w -> w.active && (w.retryAt == null || !now.isBefore(w.retryAt))).toList();
        }
        for (Webhook w : due) {
            try {
                synchronized (w) {
                    changed |= deliver(w, now);
                }
            } catch (RuntimeException e) {
                LOG.warn("Webhook {} nicht zugestellt: {}", w.id, e.toString());
            }
        }
        if (changed) {
            save();
        }
    }

    /** Stellt neue Ereignisse eines Abos zu; liefert, ob sich sein Zustand geändert hat. */
    @SuppressWarnings("unchecked")
    boolean deliver(Webhook w, Instant now) {
        if (!w.principal.equals(principal.get()) || !events.webhooksAvailable()) {
            return end(w, McpError.builder(EventService.FORBIDDEN).message("Zugang entzogen (Token geändert).")
                    .build());
        }
        Map<String, Object> r;
        try {
            r = events.poll(events.parse(w.params()).withCursor(w.cursor));
        } catch (McpError e) {
            if (e.getJsonRpcError().code() == EventService.NOT_FOUND) {
                return end(w, e);
            }
            return false; // Quelle gerade nicht erreichbar – nächster Durchlauf
        }
        String before = w.cursor;
        if (Boolean.TRUE.equals(r.get("truncated"))) {
            if (!post(w, "msg_gap_" + HexFormat.of().formatHex(bytes(8)),
                    Map.of("type", "gap", "cursor", r.get("cursor")), now)) {
                return true;
            }
            // nach der Lücke weiter ab dem neuen Stand
            w.cursor = (String) r.get("cursor");
            r = events.poll(events.parse(w.params()).withCursor(w.cursor));
        }
        for (Map<String, Object> e : (List<Map<String, Object>>) r.get("events")) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("eventId", e.get("eventId"));
            body.put("name", e.get("name"));
            body.put("timestamp", e.get("timestamp"));
            body.put("data", e.get("data"));
            body.put("cursor", e.get("cursor"));
            // gleiche ID bei jeder Wiederholung desselben Ereignisses
            String messageId = "msg_" + sha256(w.id + "\n" + e.get("cursor")).substring(0, 24);
            if (!post(w, messageId, body, now)) {
                return true;
            }
            w.cursor = (String) e.get("cursor");
        }
        if (!Boolean.TRUE.equals(r.get("hasMore"))) {
            w.cursor = (String) r.get("cursor");
        }
        return !w.cursor.equals(before);
    }

    /** Sendet; bei Erfolg (oder 413) {@code true}, sonst Fehlerzustand gesetzt und {@code false}. */
    private boolean post(Webhook w, String messageId, Map<String, Object> body, Instant now) {
        String reason;
        try {
            WebhookSender.Response r = send(w.url, w.secret, messageId, body, w.id);
            if (r.status() / 100 == 2 || r.status() == 413) { // 413: zu groß, nicht wiederholen
                w.lastDeliveryAt = now;
                w.lastError = null;
                w.failedSince = null;
                w.retryAt = null;
                w.attempts = 0;
                return true;
            }
            if (r.status() == 410) { // Empfänger will nichts mehr
                synchronized (webhooks) {
                    webhooks.remove(w.id);
                }
                return false;
            }
            reason = category(r.status());
        } catch (WebhookSender.DeliveryException e) {
            reason = e.reason();
        } catch (IOException | RuntimeException e) {
            reason = "connection_refused";
        }
        w.lastError = reason;
        w.failedSince = w.failedSince == null ? now : w.failedSince;
        w.attempts++;
        w.retryAt = now.plus(TICK.multipliedBy(1L << Math.min(w.attempts, 5))); // 30 s … 8 min
        if (!now.isBefore(w.failedSince.plus(SUSPEND_AFTER))) {
            w.active = false;
        }
        return false;
    }

    /** Beendet ein Abo mit {@code {"type":"terminated"}} (Zustellung best effort). */
    private boolean end(Webhook w, McpError error) {
        try {
            send(w.url, w.secret, "msg_terminated_" + HexFormat.of().formatHex(bytes(8)),
                    Map.of("type", "terminated", "error", EventService.error(error)), w.id);
        } catch (IOException | RuntimeException e) {
            LOG.debug("Ende von Webhook {} nicht zugestellt: {}", w.id, e.toString());
        }
        synchronized (webhooks) {
            webhooks.remove(w.id);
        }
        return true;
    }

    private WebhookSender.Response send(String url, String secret, String messageId, Map<String, Object> body,
                                        String subscriptionId) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(body);
        String timestamp = Long.toString(Instant.now().getEpochSecond());
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("webhook-id", messageId);
        headers.put("webhook-timestamp", timestamp);
        headers.put("webhook-signature", signature(secret, messageId, timestamp, bytes));
        if (subscriptionId != null) {
            headers.put("X-MCP-Subscription-Id", subscriptionId);
        }
        return sender.post(URI.create(url), headers, bytes);
    }

    /** Standard Webhooks: {@code v1,} + Base64(HMAC-SHA256(secret, id.timestamp.body)). */
    static String signature(String secret, String messageId, String timestamp, byte[] body) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(Base64.getDecoder().decode(secret.substring(6)), "HmacSHA256"));
            mac.update((messageId + "." + timestamp + ".").getBytes(StandardCharsets.UTF_8));
            return "v1," + Base64.getEncoder().encodeToString(mac.doFinal(body));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String category(int status) {
        return status >= 500 ? "http_5xx" : "http_4xx"; // auch 3xx: Weiterleitungen werden nicht verfolgt
    }

    Map<String, Webhook> snapshot() {
        synchronized (webhooks) {
            return Map.copyOf(webhooks);
        }
    }

    // ---------------------------------------------------------------- Ablage

    private void load() {
        if (file == null || !Files.exists(file)) {
            return;
        }
        try {
            List<Map<String, Object>> stored = JSON.readValue(file.toFile(), new TypeReference<>() { });
            for (Map<String, Object> m : stored) {
                @SuppressWarnings("unchecked")
                Webhook w = new Webhook((String) m.get("id"), (String) m.get("principal"), (String) m.get("url"),
                        (String) m.get("name"), (Map<String, Object>) m.get("arguments"));
                w.secret = decrypt.apply((String) m.get("secret"));
                w.expires = m.get("expires") == null ? null : Instant.parse((String) m.get("expires"));
                w.cursor = (String) m.get("cursor");
                w.active = Boolean.TRUE.equals(m.get("active"));
                webhooks.put(w.id, w);
                // geprüft war der Endpunkt schon beim Anlegen
                verified.add(w.principal + "\n" + w.url);
            }
        } catch (RuntimeException e) {
            LOG.warn("Webhook-Abos aus {} nicht lesbar: {}", file, e.toString());
        }
    }

    private void save() {
        if (file == null) {
            return;
        }
        List<Map<String, Object>> out = new ArrayList<>();
        synchronized (webhooks) {
            for (Webhook w : webhooks.values()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", w.id);
                m.put("principal", w.principal);
                m.put("url", w.url);
                m.put("name", w.name);
                m.put("arguments", w.arguments);
                m.put("secret", encrypt.apply(w.secret));
                m.put("expires", w.expires == null ? null : w.expires.toString());
                m.put("cursor", w.cursor);
                m.put("active", w.active);
                out.add(m);
            }
        }
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            JSON.writeValue(tmp.toFile(), out);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Webhook-Abos nicht gespeichert: {}", e.toString());
        }
    }

    private static byte[] bytes(int n) {
        byte[] b = new byte[n];
        RANDOM.nextBytes(b);
        return b;
    }

    static String sha256(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }
}
