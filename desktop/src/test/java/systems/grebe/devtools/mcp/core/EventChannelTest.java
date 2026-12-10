package systems.grebe.devtools.mcp.core;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

class EventChannelTest {

    /** Meldet mit leeren Argumenten, solange {@link #notify} an ist. */
    static final class Watched extends EventServiceTest.Fake {
        boolean notify = true;

        @Override
        public Map<String, Object> channelArguments() {
            return notify ? Map.of() : null;
        }

        @Override
        public String channelText(Map<String, Object> data) {
            return "fertig: " + data.get("key");
        }
    }

    final Watched source = new Watched();
    final EventService events = new EventService(List.of(source), null, null, Duration.ZERO, () -> false);
    final ChannelEvents channel = new ChannelEvents();
    final EventChannel bridge = new EventChannel(events, channel, List.of(source));
    final List<ChannelEvents.Event> received = new CopyOnWriteArrayList<>();
    final Consumer<ChannelEvents.Event> listener = received::add;

    @Test
    void newEventsReachClaudeCodeOnlyWhileABridgeIsConnected() {
        bridge.tick(); // kein Proxy: nichts abgefragt
        assertThat(source.scans).isZero();

        channel.subscribe(listener, -1);
        source.add("1:success");
        bridge.tick(); // Ausgangslage
        assertThat(received).isEmpty();

        source.add("2:failed");
        bridge.tick();
        assertThat(received).singleElement().satisfies(e -> {
            assertThat(e.content()).isEqualTo("fertig: 2:failed");
            assertThat(e.meta()).containsEntry("event", "pipeline.finished").containsEntry("key", "2:failed")
                    .containsEntry("event_source", "events");
        });

        // Proxy kurz weg: was dazwischen passiert, kommt danach
        channel.unsubscribe(listener);
        source.add("3:success");
        bridge.tick();
        channel.subscribe(listener, -1);
        bridge.tick();
        assertThat(received).extracting(ChannelEvents.Event::content).containsExactly("fertig: 2:failed",
                "fertig: 3:success");
    }

    @Test
    void switchedOffTypesAreNotReported() {
        channel.subscribe(listener, -1);
        source.notify = false;
        bridge.tick();
        source.add("x");
        bridge.tick();
        assertThat(source.scans).isZero();
        assertThat(received).isEmpty();
    }
}
