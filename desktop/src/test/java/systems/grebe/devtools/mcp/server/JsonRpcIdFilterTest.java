package systems.grebe.devtools.mcp.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class JsonRpcIdFilterTest {

    static Object id(String body) {
        return JsonRpcIdFilter.streamRequestId(body.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void readsTheIdOfAStreamRequestOnly() {
        assertThat(id("{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"events/stream\",\"params\":{}}")).isEqualTo(7);
        assertThat(id("{\"jsonrpc\":\"2.0\",\"id\":\"a-1\",\"method\":\"events/stream\"}")).isEqualTo("a-1");
        assertThat(id("{\"jsonrpc\":\"2.0\",\"id\":7,\"method\":\"tools/call\",\"params\":{\"x\":\"events/stream\"}}"))
                .isNull();
        assertThat(id("kein json events/stream")).isNull();
    }
}
