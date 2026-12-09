package systems.grebe.devtools.mcp.core;

import java.lang.reflect.Field;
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
import java.util.function.Supplier;

import io.modelcontextprotocol.server.McpAsyncServerExchange;
import io.modelcontextprotocol.spec.McpError;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.json.JsonMapper;

/**
 * MCP-Events-Extension ({@code io.modelcontextprotocol/events}, Beta): Clients fragen mit {@code events/list} die
 * Ereignistypen ab und holen neue Ereignisse mit {@code events/poll} oder bekommen sie per {@code events/stream}
 * zugeschickt (Push). Die Typen liefern {@link EventSource}-Beans der
 * Module (Pilot: Pipelines und Pull Requests); angeboten wird ein Typ nur, solange sein Tool aktiv ist.
 *
 * <p>Je Abo (Name + Argumente) führt der Dienst ein Protokoll: Jeder Poll fragt die Quelle nach dem aktuellen Stand,
 * neue {@code eventId}s bekommen eine fortlaufende Nummer. Der Cursor ist {@code <Protokoll-ID>:<Nummer>} – ein Cursor
 * aus einem früheren Programmlauf oder hinter der Aufbewahrung ergibt {@code truncated: true}.
 *
 * <p>Push ist dasselbe Protokoll: der offene {@code events/stream}-Request fragt die Quelle alle {@code heartbeatMs}
 * ab und schickt neue Ereignisse, sonst einen Heartbeat. Er endet, wenn der Client abbricht oder die Verbindung reißt.
 *
 * <p>shortcut: kein Webhook (braucht Endpunktprüfung, SSRF-Schutz und dauerhafte Abos) – nachrüsten, sobald ein Client
 * ihn verlangt. Protokolle nur im Speicher.
 */
@Component
public class EventService {

    public static final String EXTENSION = "io.modelcontextprotocol/events";
    static final String LIST = "events/list";
    static final String POLL = "events/poll";
    static final String STREAM = "events/stream";
    static final String SUBSCRIPTION_ID = "io.modelcontextprotocol/subscriptionId";
    static final long MIN_HEARTBEAT_MS = 10_000;
    static final long MAX_HEARTBEAT_MS = 60_000;

    /** Fehlercodes der Extension. */
    static final int NOT_FOUND = -32023;

    static final int RETAINED = 500;
    static final int MAX_SUBSCRIPTIONS = 200;
    static final int NEXT_POLL_MS = 30_000;
    private static final int MAX_SEEN = 5_000;
    private static final int DEFAULT_MAX_EVENTS = 100;
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private final Map<String, EventSource> sources = new LinkedHashMap<>();
    private final ToolRegistry registry;
    /** Protokolle je Abo, die am längsten unbenutzten fallen zuerst heraus. */
    private final Map<String, Log> logs = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Log> eldest) {
            return size() > MAX_SUBSCRIPTIONS;
        }
    };

    @Autowired
    public EventService(List<EventSource> sources, ToolRegistry registry, LiveInstructionsTransport transport) {
        this(sources, registry);
        transport.addExtension(EXTENSION, Map.of());
        // die Quellen fragen entfernte Systeme ab – nicht im Thread des Transports
        transport.addRequestHandler(LIST, (exchange, params) -> Mono.<Object>fromCallable(this::list)
                .subscribeOn(Schedulers.boundedElastic()));
        transport.addRequestHandler(POLL, (exchange, params) -> Mono.<Object>fromCallable(() -> withoutEventCursors(
                poll(params))).subscribeOn(Schedulers.boundedElastic()));
        transport.addRequestHandler(STREAM, (exchange, params) -> Mono.defer(() -> {
            McpSession session = session(exchange);
            return stream(session::sendNotification, params, Duration.ofMillis(MIN_HEARTBEAT_MS));
        }));
    }

    /** Ohne Registry: alle Typen aktiv (Tests). */
    EventService(List<EventSource> sources, ToolRegistry registry) {
        this.registry = registry;
        sources.forEach(s -> this.sources.put(s.name(), s));
    }

    Map<String, Object> list() {
        List<Map<String, Object>> events = new ArrayList<>();
        for (EventSource s : sources.values()) {
            if (active(s)) {
                events.add(Map.of("name", s.name(), "title", s.title(), "description", s.description(),
                        "delivery", List.of("poll", "push"), "inputSchema", s.inputSchema(),
                        "payloadSchema", s.payloadSchema()));
            }
        }
        return Map.of("resultType", "complete", "events", events);
    }

    Map<String, Object> poll(Object params) {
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
        String cursor = p.get("cursor") instanceof String c ? c : null;
        Long maxAgeMs = p.get("maxAgeMs") instanceof Number n ? n.longValue() : null;
        int maxEvents = p.get("maxEvents") instanceof Number n ? Math.max(1, n.intValue()) : DEFAULT_MAX_EVENTS;

        List<EventSource.Occurrence> current;
        try {
            current = inScope(() -> source.scan(args));
        } catch (IllegalArgumentException e) {
            throw invalid(e.getMessage());
        } catch (RuntimeException e) {
            throw McpError.builder(McpSchema.ErrorCodes.INTERNAL_ERROR)
                    .message(source.name() + ": " + ManagedToolCallback.describe(e)).build();
        }
        Log log;
        synchronized (logs) {
            log = logs.computeIfAbsent(source.name() + JSON.writeValueAsString(args), k -> new Log());
        }
        return log.poll(source.name(), current, cursor, maxAgeMs, maxEvents, Instant.now());
    }

    /**
     * Push-Abo: prüft und liest wie {@link #poll} (Fehler dort beenden den Request sofort), meldet
     * {@code notifications/events/active} und fragt danach alle {@code heartbeatMs} nach. Endet erst, wenn der Client
     * abbricht (Cancel der Mono), das Senden scheitert oder der Typ wegfällt.
     *
     * @param minHeartbeat kleinster gewährter Abstand (Tests kürzer)
     */
    Mono<Object> stream(BiFunction<String, Object, Mono<Void>> send, Object params, Duration minHeartbeat) {
        Map<String, Object> request = new HashMap<>();
        if (params instanceof Map<?, ?> m) {
            m.forEach((k, v) -> request.put(String.valueOf(k), v));
        }
        long heartbeatMs = Math.clamp(request.remove("heartbeatMs") instanceof Number n ? n.longValue()
                : NEXT_POLL_MS, minHeartbeat.toMillis(), MAX_HEARTBEAT_MS);
        // shortcut: eigene ID statt der Request-ID (das SDK reicht sie nicht durch); bei Streamable HTTP hat jedes
        // Abo ohnehin seinen eigenen SSE-Stream, die ID dient nur der Zuordnung
        Map<String, Object> meta = Map.of(SUBSCRIPTION_ID, "sub_" + UUID.randomUUID().toString().substring(0, 12));
        Map<String, Object> done = Map.of("resultType", "complete", "_meta", meta);
        return Mono.fromCallable(() -> poll(request)).subscribeOn(Schedulers.boundedElastic()).flatMap(first -> {
            AtomicReference<Object> cursor = new AtomicReference<>(first.get("cursor"));
            Mono<Void> start = send.apply("notifications/events/active", active(first, heartbeatMs, meta))
                    .then(deliver(send, first, meta));
            Flux<Void> loop = Flux.interval(Duration.ofMillis(heartbeatMs), Schedulers.boundedElastic())
                    .onBackpressureDrop()
                    .concatMap(tick -> {
                        request.put("cursor", cursor.get());
                        Map<String, Object> r;
                        try {
                            r = poll(request);
                        } catch (McpError e) {
                            McpSchema.JSONRPCResponse.JSONRPCError err = e.getJsonRpcError();
                            Map<String, Object> error = new HashMap<>(Map.of("code", err.code(), "message",
                                    err.message()));
                            if (err.data() != null) {
                                error.put("data", err.data());
                            }
                            if (err.code() == NOT_FOUND) { // Typ abgeschaltet: Abo endet
                                return send.apply("notifications/events/terminated", Map.of("error", error,
                                        "_meta", meta)).then(Mono.error(new Terminated()));
                            }
                            return send.apply("notifications/events/error", Map.of("error", error, "_meta", meta));
                        }
                        cursor.set(r.get("cursor"));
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
     * shortcut: internes Feld per Reflection, weil das SDK (2.2) Handlern nur Logging/Progress zu senden erlaubt – nach
     * einem SDK-Update prüfen, ob es dafür eine API gibt.
     */
    static McpSession session(McpAsyncServerExchange exchange) {
        try {
            Field f = McpAsyncServerExchange.class.getDeclaredField("session");
            f.setAccessible(true);
            return (McpSession) f.get(exchange);
        } catch (ReflectiveOperationException | RuntimeException e) {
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

    private static McpError invalid(String message) {
        return McpError.builder(McpSchema.ErrorCodes.INVALID_PARAMS).message(message).build();
    }

    /** Ereignisse eines Abos. */
    static final class Log {
        private record Entry(long seq, Instant time, String eventId, Map<String, Object> data) {
        }

        private final String id = UUID.randomUUID().toString().substring(0, 8);
        private final Deque<Entry> entries = new ArrayDeque<>();
        private final LinkedHashSet<String> seen = new LinkedHashSet<>();
        private boolean primed;
        private long seq;

        synchronized Map<String, Object> poll(String name, List<EventSource.Occurrence> current, String cursor,
                                              Long maxAgeMs, int maxEvents, Instant now) {
            record(current, now);
            long from = seq;
            boolean truncated = false;
            if (cursor != null) {
                Long n = parse(cursor);
                long oldest = entries.isEmpty() ? seq : entries.peekFirst().seq() - 1;
                if (n == null || n > seq) {
                    truncated = true; // fremder Cursor (z.B. vor einem Neustart): ab jetzt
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
            for (EventSource.Occurrence o : current) {
                if (seen.add(o.eventId()) && primed) {
                    entries.addLast(new Entry(++seq, now, o.eventId(), o.data()));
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
    }
}
