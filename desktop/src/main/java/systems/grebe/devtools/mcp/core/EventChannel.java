package systems.grebe.devtools.mcp.core;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import io.modelcontextprotocol.spec.McpError;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Meldet neue Ereignisse der {@link EventSource}s zusätzlich als Channel-Nachricht an Claude Code ({@link ChannelEvents},
 * über den stdio-Proxy) – Claude Code kennt die Events-Extension nicht, Channels aber schon. Welche Typen mit welchen
 * Argumenten, bestimmt {@link EventSource#channelArguments()} (Schalter im jeweiligen Modul).
 *
 * <p>Gefragt wird nur, solange ein Proxy verbunden ist; der Cursor bleibt dazwischen stehen, so dass nach einer kurzen
 * Unterbrechung Verpasstes nachkommt (das Protokoll des {@link EventService} hält es vor).
 */
@Component
public class EventChannel {

    private static final Logger LOG = LoggerFactory.getLogger(EventChannel.class);

    private final EventService events;
    private final ChannelEvents channel;
    private final List<EventSource> sources;
    /** Cursor je Abo (Typ + Argumente). */
    private final Map<String, String> cursors = new HashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
            Thread.ofPlatform().daemon().name("event-channel").factory());

    public EventChannel(EventService events, ChannelEvents channel, List<EventSource> sources) {
        this.events = events;
        this.channel = channel;
        this.sources = sources;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        long ms = EventService.SCAN_INTERVAL.toMillis();
        scheduler.scheduleWithFixedDelay(this::tick, ms, ms, TimeUnit.MILLISECONDS);
    }

    @PreDestroy
    public void stop() {
        scheduler.shutdownNow();
    }

    /** Ein Durchlauf über alle gemeldeten Typen. */
    synchronized void tick() {
        if (channel.subscribers() == 0) {
            return;
        }
        for (EventSource s : sources) {
            try {
                Map<String, Object> args = s.channelArguments();
                if (args != null) {
                    deliver(s, args);
                }
            } catch (McpError e) {
                // Modul aus oder Quelle nicht erreichbar – beim nächsten Durchlauf wieder
                LOG.debug("{} nicht an Claude Code gemeldet: {}", s.name(), e.getMessage());
            } catch (RuntimeException e) {
                LOG.warn("{} nicht an Claude Code gemeldet", s.name(), e);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private void deliver(EventSource s, Map<String, Object> args) {
        EventService.Request request = events.parse(Map.of("name", s.name(), "arguments", args));
        String key = request.key();
        Map<String, Object> r = events.poll(request.withCursor(cursors.get(key)));
        for (Map<String, Object> e : (List<Map<String, Object>>) r.get("events")) {
            Map<String, Object> data = (Map<String, Object>) e.get("data");
            Map<String, String> meta = new LinkedHashMap<>();
            meta.put("event", s.name());
            if (data.get("key") != null) {
                meta.put("key", String.valueOf(data.get("key")));
            }
            channel.publish("events", s.channelText(data), meta);
        }
        cursors.put(key, (String) r.get("cursor"));
    }
}
