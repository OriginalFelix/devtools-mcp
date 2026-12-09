package systems.grebe.devtools.mcp.core;

import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import io.modelcontextprotocol.server.McpAsyncServerExchange;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import systems.grebe.devtools.mcp.config.SettingsStore;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * MCP-Events-Extension ({@code io.modelcontextprotocol/events}, Beta): Clients fragen mit {@code events/list} die
 * Ereignistypen ab und holen neue Ereignisse mit {@code events/poll}, bekommen sie per {@code events/stream} zugeschickt
 * (Push) oder per Webhook ({@link EventWebhooks}). Die Typen liefern {@link EventSource}-Beans der Module (Pilot:
 * Pipelines und Pull Requests); angeboten wird ein Typ nur, solange sein Tool aktiv ist.
 *
 * <p>Je Abo (Name + Argumente) führt der Dienst ein Protokoll: Höchstens alle {@link #SCAN_INTERVAL} fragt er die Quelle
 * nach dem aktuellen Stand – egal wie viele Clients pollen oder streamen –, neue {@code eventId}s bekommen eine
 * fortlaufende Nummer. Der Cursor ist {@code <Protokoll-ID>:<Nummer>}; ein Cursor hinter der Aufbewahrung oder aus
 * einem gelöschten Protokoll ergibt {@code truncated: true}. Die Protokolle liegen in {@code events.json} und überstehen
 * einen Neustart: Was in der Zwischenzeit passiert ist, meldet der erste Scan danach.
 *
 * <p>Push ist dasselbe Protokoll: der offene {@code events/stream}-Request schaut alle {@code heartbeatMs} nach und
 * schickt neue Ereignisse, sonst einen Heartbeat. Er endet, wenn der Client abbricht oder die Verbindung reißt.
 */
@Component
public class EventService {

    public static final String EXTENSION = "io.modelcontextprotocol/events";
    /** Schlüssel der JSON-RPC-ID im Transport-Kontext (gesetzt von {@code JsonRpcIdFilter}). */
    public static final String REQUEST_ID = "devtools.jsonrpc.id";
    static final String LIST = "events/list";
    static final String POLL = "events/poll";
    static final String STREAM = "events/stream";
    static final String SUBSCRIPTION_ID = "io.modelcontextprotocol/subscriptionId";
    static final long MIN_HEARTBEAT_MS = 10_000;
    static final long MAX_HEARTBEAT_MS = 60_000;
    /** Kleinster Abstand zwischen zwei Abfragen derselben Quelle mit denselben Argumenten. */
    static final Duration SCAN_INTERVAL = Duration.ofSeconds(30);

    /** Fehlercodes der Extension. */
    static final int NOT_FOUND = -32023;
    static final int FORBIDDEN = -32024;
    static final int RESOURCE_EXHAUSTED = -32025;
    static final int CALLBACK_ENDPOINT_ERROR = -32027;

    static final int RETAINED = 500;
    static final int MAX_SUBSCRIPTIONS = 200;
    static final int NEXT_POLL_MS = 30_000;
    private static final int MAX_SEEN = 5_000;
    private static final int DEFAULT_MAX_EVENTS = 100;
    private static final Logger LOG = LoggerFactory.getLogger(EventService.class);
    private static final JsonMapper JSON = JsonMapper.builder().build();
    /** Session des Exchange für eigene Notifications; {@code null}: kein Push. */
    private static final Field SESSION = sessionField();

    private final Map<String, EventSource> sources = new LinkedHashMap<>();
    private final ToolRegistry registry;
    private final Path file;
    private final Duration scanInterval;
    private final BooleanSupplier webhooks;
    /** Protokolle je Abo, die am längsten unbenutzten fallen zuerst heraus. */
    private final Map<String, Log> logs = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Log> eldest) {
            return size() > MAX_SUBSCRIPTIONS;
        }
    };

    @Autowired
    public EventService(List<EventSource> sources, ToolRegistry registry, LiveInstructionsTransport transport,
                        SettingsStore store) {
        // Webhooks nur mit angemeldetem Gegenüber: das Bearer-Token des Servers
        this(sources, registry, store.dir().resolve("events.json"), SCAN_INTERVAL, () -> store.server().authEnabled());
        transport.addExtension(EXTENSION, Map.of());
        // die Quellen fragen entfernte Systeme ab – nicht im Thread des Transports
        transport.addRequestHandler(LIST, (exchange, params) -> Mono.<Object>fromCallable(this::list)
                .subscribeOn(Schedulers.boundedElastic()));
        transport.addRequestHandler(POLL, (exchange, params) -> Mono.<Object>fromCallable(() -> withoutEventCursors(
                poll(params))).subscribeOn(Schedulers.boundedElastic()));
        if (SESSION != null) {
            transport.addRequestHandler(STREAM, (exchange, params) -> Mono.defer(() -> stream(
                    session(exchange)::sendNotification, params, Duration.ofMillis(MIN_HEARTBEAT_MS),
                    exchange.transportContext().get(REQUEST_ID))));
        }
    }

    /**
     * @param file     Ablage der Protokolle; {@code null}: nur im Speicher
     * @param webhooks ob Webhooks angeboten werden
     */
    EventService(List<EventSource> sources, ToolRegistry registry, Path file, Duration scanInterval,
                 BooleanSupplier webhooks) {
        this.registry = registry;
        this.file = file;
        this.scanInterval = scanInterval;
        this.webhooks = webhooks;
        sources.forEach(s -> this.sources.put(s.name(), s));
        load();
    }

    Map<String, Object> list() {
        List<String> delivery = new ArrayList<>(List.of("poll"));
        if (SESSION != null) {
            delivery.add("push");
        }
        if (webhooks.getAsBoolean()) {
            delivery.add("webhook");
        }
        List<Map<String, Object>> events = new ArrayList<>();
        for (EventSource s : sources.values()) {
            if (active(s)) {
                events.add(Map.of("name", s.name(), "title", s.title(), "description", s.description(),
                        "delivery", delivery, "inputSchema", s.inputSchema(), "payloadSchema", s.payloadSchema()));
            }
        }
        return Map.of("resultType", "complete", "events", events);
    }

    boolean webhooksAvailable() {
        return webhooks.getAsBoolean();
    }

    /**
     * Geprüfte Abo-Angaben.
     *
     * @param args nach Schlüssel sortiert – gleiche Argumente ergeben dasselbe Abo
     */
    record Request(EventSource source, Map<String, Object> args, String cursor, Long maxAgeMs, int maxEvents) {
        String key() {
            return source.name() + JSON.writeValueAsString(args);
        }

        Request withCursor(String value) {
            return new Request(source, args, value, null, maxEvents);
        }
    }

    /** Prüft Name und Argumente; NotFound für unbekannte oder abgeschaltete Typen, InvalidParams für Argumente. */
    Request parse(Object params) {
        Map<?, ?> p = params instanceof Map<?, ?> m ? m : Map.of();
        EventSource source = p.get("name") instanceof String n ? sources.get(n) : null;
        if (source == null || !active(source)) {
            throw McpError.builder(NOT_FOUND).message("Unbekannter Ereignistyp: " + p.get("name"))
                    .data(Map.of("kind", "event")).build();
        }
        if (!(p.get("arguments") instanceof Map<?, ?> rawArgs)) {
            throw invalid("'arguments' fehlt (Objekt, ggf. leer).");
        }
        Map<String, Object> args = new TreeMap<>();
        Object allowed = source.inputSchema().get("properties");
        for (Map.Entry<?, ?> e : rawArgs.entrySet()) {
            if (!(allowed instanceof Map<?, ?> props && props.containsKey(e.getKey()))) {
                throw invalid("Unbekanntes Argument '" + e.getKey() + "' für " + source.name() + ".");
            }
            args.put(String.valueOf(e.getKey()), e.getValue());
        }
        return new Request(source, args, p.get("cursor") instanceof String c ? c : null,
                p.get("maxAgeMs") instanceof Number n ? n.longValue() : null,
                p.get("maxEvents") instanceof Number n ? Math.max(1, n.intValue()) : DEFAULT_MAX_EVENTS);
    }

    Map<String, Object> poll(Object params) {
        return poll(parse(params));
    }

    Map<String, Object> poll(Request request) {
        Log log;
        synchronized (logs) {
            log = logs.computeIfAbsent(request.key(), k -> new Log());
        }
        Instant now = Instant.now();
        List<EventSource.Occurrence> current = null;
        if (log.scanDue(now, scanInterval)) {
            try {
                current = inScope(() -> request.source().scan(request.args()));
            } catch (IllegalArgumentException e) {
                throw invalid(e.getMessage());
            } catch (RuntimeException e) {
                throw McpError.builder(McpSchema.ErrorCodes.INTERNAL_ERROR)
                        .message(request.source().name() + ": " + ManagedToolCallback.describe(e)).build();
            }
        }
        Map<String, Object> result = log.poll(request.source().name(), current, request.cursor(), request.maxAgeMs(),
                request.maxEvents(), now);
        if (log.takeDirty()) {
            save();
        }
        return result;
    }

    /**
     * Push-Abo: prüft und liest wie {@link #poll} (Fehler dort beenden den Request sofort), meldet
     * {@code notifications/events/active} und schaut danach alle {@code heartbeatMs} nach. Endet erst, wenn der Client
     * abbricht (Cancel der Mono), das Senden scheitert oder der Typ wegfällt.
     *
     * @param minHeartbeat   kleinster gewährter Abstand (Tests kürzer)
     * @param subscriptionId ID des {@code events/stream}-Requests; {@code null}: eine eigene
     */
    Mono<Object> stream(BiFunction<String, Object, Mono<Void>> send, Object params, Duration minHeartbeat,
                        Object subscriptionId) {
        Map<String, Object> raw = new HashMap<>();
        if (params instanceof Map<?, ?> m) {
            m.forEach((k, v) -> raw.put(String.valueOf(k), v));
        }
        long heartbeatMs = Math.clamp(raw.remove("heartbeatMs") instanceof Number n ? n.longValue()
                : NEXT_POLL_MS, minHeartbeat.toMillis(), MAX_HEARTBEAT_MS);
        Map<String, Object> meta = Map.of(SUBSCRIPTION_ID, subscriptionId != null ? subscriptionId
                : "sub_" + UUID.randomUUID().toString().substring(0, 12));
        Map<String, Object> done = Map.of("resultType", "complete", "_meta", meta);
        return Mono.fromCallable(() -> parse(raw)).subscribeOn(Schedulers.boundedElastic()).flatMap(request -> {
            Map<String, Object> first = poll(request);
            AtomicReference<String> cursor = new AtomicReference<>((String) first.get("cursor"));
            Mono<Void> start = send.apply("notifications/events/active", active(first, heartbeatMs, meta))
                    .then(deliver(send, first, meta));
            Flux<Void> loop = Flux.interval(Duration.ofMillis(heartbeatMs), Schedulers.boundedElastic())
                    .onBackpressureDrop()
                    .concatMap(tick -> {
                        Map<String, Object> r;
                        try {
                            r = poll(parse(raw).withCursor(cursor.get()));
                        } catch (McpError e) {
                            Map<String, Object> error = error(e);
                            if (e.getJsonRpcError().code() == NOT_FOUND) { // Typ abgeschaltet: Abo endet
                                return send.apply("notifications/events/terminated", Map.of("error", error,
                                        "_meta", meta)).then(Mono.error(new Terminated()));
                            }
                            return send.apply("notifications/events/error", Map.of("error", error, "_meta", meta));
                        }
                        cursor.set((String) r.get("cursor"));
                        Mono<Void> gap = Boolean.TRUE.equals(r.get("truncated"))
                                ? send.apply("notifications/events/active", active(r, heartbeatMs, meta))
                                : Mono.empty();
                        return gap.then(((List<?>) r.get("events")).isEmpty()
                                ? send.apply("notifications/events/heartbeat", Map.of("cursor", r.get("cursor"),
                                "_meta", meta))
                                : deliver(send, r, meta));
                    });
            // Abbruch durch den Client cancelt diese Kette; ein Sendefehler heißt: Verbindung weg
            return start.thenMany(loop).then().onErrorResume(e -> Mono.empty()).thenReturn((Object) done);
        });
    }

    /** Fehlerobjekt {@code {code, message, data?}} für Notifications und Webhook-Umschläge. */
    static Map<String, Object> error(McpError e) {
        McpSchema.JSONRPCResponse.JSONRPCError err = e.getJsonRpcError();
        Map<String, Object> error = new LinkedHashMap<>(Map.of("code", err.code(), "message", err.message()));
        if (err.data() != null) {
            error.put("data", err.data());
        }
        return error;
    }

    private static Map<String, Object> active(Map<String, Object> poll, long heartbeatMs, Map<String, Object> meta) {
        return Map.of("cursor", poll.get("cursor"), "truncated", poll.get("truncated"), "heartbeatMs", heartbeatMs,
                "_meta", meta);
    }

    @SuppressWarnings("unchecked")
    private static Mono<Void> deliver(BiFunction<String, Object, Mono<Void>> send, Map<String, Object> poll,
                                      Map<String, Object> meta) {
        return Flux.fromIterable((List<Map<String, Object>>) poll.get("events")).concatMap(e -> {
            Map<String, Object> params = new LinkedHashMap<>(e);
            params.put("_meta", meta);
            return send.apply("notifications/events/event", params);
        }).then();
    }

    /** Bei {@code events/poll} tragen die Ereignisse keinen eigenen Cursor (nur Push und Webhook). */
    @SuppressWarnings("unchecked")
    static Map<String, Object> withoutEventCursors(Map<String, Object> poll) {
        Map<String, Object> out = new LinkedHashMap<>(poll);
        out.put("events", ((List<Map<String, Object>>) poll.get("events")).stream().map(e -> {
            Map<String, Object> copy = new LinkedHashMap<>(e);
            copy.remove("cursor");
            return copy;
        }).toList());
        return out;
    }

    /**
     * Die Session des Requests, über die Notifications im selben Stream landen.
     * shortcut: internes Feld per Reflection, weil das SDK (2.2) Handlern nur Logging/Progress zu senden erlaubt. Fehlt
     * das Feld nach einem SDK-Update, bietet der Server kein Push mehr an (Warnung im Log) statt zur Laufzeit zu
     * scheitern; dann prüfen, ob das SDK eine API dafür hat.
     */
    private static Field sessionField() {
        try {
            Field f = McpAsyncServerExchange.class.getDeclaredField("session");
            if (!McpSession.class.isAssignableFrom(f.getType())) {
                throw new NoSuchFieldException("session hat den Typ " + f.getType());
            }
            f.setAccessible(true);
            return f;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOG.warn("Events per Push (events/stream) nicht verfügbar: {}", e.toString());
            return null;
        }
    }

    static boolean pushAvailable() {
        return SESSION != null;
    }

    private static McpSession session(McpAsyncServerExchange exchange) {
        try {
            return (McpSession) SESSION.get(exchange);
        } catch (ReflectiveOperationException e) {
            throw McpError.builder(McpSchema.ErrorCodes.INTERNAL_ERROR).message("Push nicht verfügbar: " + e).build();
        }
    }

    /** Abo regulär beendet (nach {@code notifications/events/terminated}). */
    private static final class Terminated extends RuntimeException {
        Terminated() {
            super(null, null, false, false);
        }
    }

    private boolean active(EventSource s) {
        return registry == null || registry.localRuntime().isActive(s.moduleId(), s.tool());
    }

    private <T> T inScope(Supplier<T> body) {
        return registry == null ? body.get() : ToolScope.callIn(registry.localRuntime().scope(), body);
    }

    static McpError invalid(String message) {
        return McpError.builder(McpSchema.ErrorCodes.INVALID_PARAMS).message(message).build();
    }

    // ---------------------------------------------------------------- Ablage

    private void load() {
        if (file == null || !Files.exists(file)) {
            return;
        }
        try {
            Map<String, Map<String, Object>> stored = JSON.readValue(file.toFile(), new TypeReference<>() { });
            synchronized (logs) {
                stored.forEach((key, state) -> logs.put(key, Log.fromMap(state)));
            }
        } catch (RuntimeException e) {
            // lieber ohne Verlauf starten als gar nicht: alte Cursor ergeben dann truncated
            LOG.warn("Ereignisprotokolle aus {} nicht lesbar: {}", file, e.toString());
        }
    }

    private void save() {
        if (file == null) {
            return;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        synchronized (logs) {
            logs.forEach((key, log) -> out.put(key, log.toMap()));
        }
        try {
            Files.createDirectories(file.getParent());
            Path tmp = file.resolveSibling(file.getFileName() + ".tmp");
            JSON.writeValue(tmp.toFile(), out);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException e) {
            LOG.warn("Ereignisprotokolle nicht gespeichert: {}", e.toString());
        }
    }

    /** Ereignisse eines Abos. */
    static final class Log {
        private record Entry(long seq, Instant time, String eventId, Map<String, Object> data) {
        }

        private final String id;
        private final Deque<Entry> entries = new ArrayDeque<>();
        private final LinkedHashSet<String> seen = new LinkedHashSet<>();
        private boolean primed;
        private long seq;
        private Instant lastScan;
        private boolean dirty;

        Log() {
            this(UUID.randomUUID().toString().substring(0, 8));
        }

        private Log(String id) {
            this.id = id;
        }

        synchronized boolean scanDue(Instant now, Duration interval) {
            return lastScan == null || !now.isBefore(lastScan.plus(interval));
        }

        synchronized boolean takeDirty() {
            boolean d = dirty;
            dirty = false;
            return d;
        }

        /** @param current aktueller Stand der Quelle; {@code null}: diesmal nicht abgefragt */
        synchronized Map<String, Object> poll(String name, List<EventSource.Occurrence> current, String cursor,
                                              Long maxAgeMs, int maxEvents, Instant now) {
            if (current != null) {
                record(current, now);
            }
            long from = seq;
            boolean truncated = false;
            if (cursor != null) {
                Long n = parse(cursor);
                long oldest = entries.isEmpty() ? seq : entries.peekFirst().seq() - 1;
                if (n == null || n > seq) {
                    truncated = true; // fremder Cursor (anderes oder verworfenes Protokoll): ab jetzt
                } else if (n < oldest) {
                    truncated = true;
                    from = oldest;
                } else {
                    from = n;
                }
                if (maxAgeMs != null) {
                    Instant floor = now.minusMillis(maxAgeMs);
                    for (Entry e : entries) {
                        if (e.seq() > from && e.time().isBefore(floor)) {
                            from = e.seq();
                            truncated = true;
                        }
                    }
                }
            }
            List<Map<String, Object>> events = new ArrayList<>();
            long last = from;
            boolean hasMore = false;
            for (Entry e : entries) {
                if (e.seq() <= from) {
                    continue;
                }
                if (events.size() == maxEvents) {
                    hasMore = true;
                    break;
                }
                events.add(Map.of("eventId", e.eventId(), "name", name, "timestamp", e.time().toString(),
                        "data", e.data(), "cursor", id + ":" + e.seq()));
                last = e.seq();
            }
            return Map.of("resultType", "complete", "events", events, "cursor", id + ":" + (hasMore ? last : seq),
                    "truncated", truncated, "hasMore", hasMore, "nextPollMs", hasMore ? 0 : NEXT_POLL_MS);
        }

        /** Neue IDs anhängen; der erste Stand ist die Ausgangslage und erzeugt keine Ereignisse. */
        private void record(List<EventSource.Occurrence> current, Instant now) {
            lastScan = now;
            for (EventSource.Occurrence o : current) {
                if (seen.add(o.eventId())) {
                    dirty = true;
                    if (primed) {
                        entries.addLast(new Entry(++seq, now, o.eventId(), o.data()));
                    }
                }
            }
            primed = true;
            while (entries.size() > RETAINED) {
                entries.removeFirst();
            }
            for (var it = seen.iterator(); seen.size() > MAX_SEEN; ) {
                it.next();
                it.remove();
            }
        }

        private Long parse(String cursor) {
            int colon = cursor.indexOf(':');
            if (colon < 0 || !cursor.substring(0, colon).equals(id)) {
                return null;
            }
            try {
                return Long.parseLong(cursor.substring(colon + 1));
            } catch (NumberFormatException e) {
                return null;
            }
        }

        synchronized Map<String, Object> toMap() {
            List<Map<String, Object>> list = new ArrayList<>();
            for (Entry e : entries) {
                list.add(Map.of("seq", e.seq(), "time", e.time().toString(), "eventId", e.eventId(), "data",
                        e.data()));
            }
            return Map.of("id", id, "seq", seq, "primed", primed, "entries", list, "seen", List.copyOf(seen));
        }

        @SuppressWarnings("unchecked")
        static Log fromMap(Map<String, Object> m) {
            Log log = new Log((String) m.get("id"));
            log.seq = ((Number) m.get("seq")).longValue();
            log.primed = Boolean.TRUE.equals(m.get("primed"));
            for (Map<String, Object> e : (List<Map<String, Object>>) m.get("entries")) {
                log.entries.addLast(new Entry(((Number) e.get("seq")).longValue(), Instant.parse((String) e.get("time")),
                        (String) e.get("eventId"), (Map<String, Object>) e.get("data")));
            }
            log.seen.addAll((List<String>) m.get("seen"));
            return log;
        }
    }
}
