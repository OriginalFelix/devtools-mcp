package systems.grebe.devtools.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class HeapLimitTest {

    @Test
    void jarWithoutHeapLimitIsRelaunchedWithLimit() {
        assertThat(DevToolsMcpApplication.heapLimitCommand("/jdk/bin/java", "/app/devtools-mcp.jar",
                List.of("-Dfoo=1"), new String[] {"--headless"}))
                .containsExactly("/jdk/bin/java", DevToolsMcpApplication.MAX_HEAP, "-Dfoo=1", "-jar",
                        "/app/devtools-mcp.jar", "--headless");
    }

    @Test
    void ownLimitIdeClasspathOrDebuggerAreLeftAlone() {
        String[] none = new String[0];
        assertThat(DevToolsMcpApplication.heapLimitCommand("java", "/app/x.jar", List.of("-Xmx2g"), none)).isNull();
        assertThat(DevToolsMcpApplication.heapLimitCommand("java", "/app/x.jar",
                List.of("-XX:MaxRAMPercentage=50"), none)).isNull();
        assertThat(DevToolsMcpApplication.heapLimitCommand("java", "/app/x.jar",
                List.of("-agentlib:jdwp=transport=dt_socket,server=y,address=5005"), none)).isNull();
        assertThat(DevToolsMcpApplication.heapLimitCommand("java", "/out/classes" + java.io.File.pathSeparator
                + "/lib/a.jar", List.of(), none)).isNull();
        assertThat(DevToolsMcpApplication.heapLimitCommand(null, "/app/x.jar", List.of(), none)).isNull();
    }
}
