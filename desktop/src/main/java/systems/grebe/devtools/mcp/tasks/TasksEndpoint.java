package systems.grebe.devtools.mcp.tasks;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import io.modelcontextprotocol.modern.server.McpServer;
import io.modelcontextprotocol.modern.server.McpSyncResponse;
import io.modelcontextprotocol.modern.server.feature.McpSyncTool;
import io.modelcontextprotocol.modern.server.feature.McpSyncToolRepository;
import io.modelcontextprotocol.modern.server.feature.ToolsFeature;
import io.modelcontextprotocol.modern.server.feature.ToolsPage;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcModernServerTransport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;
import systems.grebe.devtools.mcp.core.ManagedToolCallback;
import systems.grebe.devtools.mcp.core.ToolRegistry;
import systems.grebe.devtools.mcp.core.ToolScope;

/**
 * Zweiter MCP-Endpunkt {@value #PATH} im Protokoll 2026-07-28 mit der Tasks-Erweiterung, neben dem bisherigen
 * {@code /mcp}. Spring AI startet entweder den alten oder den neuen Server, und der neue kennt den
 * {@code initialize}-Handshake nicht – deshalb ein eigener Endpunkt statt Umstellung.
 *
 * <p>Bietet nur die lang laufenden {@link #TOOLS} an, so wie sie in der lokalen Runtime gerade aktiv sind. Hat der
 * Client die Erweiterung angemeldet, antwortet {@code tools/call} sofort mit einer Aufgabe; sonst läuft das Tool
 * wie gewohnt bis zum Ergebnis. Den Bearer-Token prüft der {@code BearerTokenFilter} (Pfad beginnt mit {@code /mcp}).
 */
@Configuration(proxyBeanMethods = false)
public class TasksEndpoint {

    public static final String PATH = "/mcp-tasks";
    static final List<String> TOOLS = List.of("build_run", "build_test");

    private final McpJsonMapper json = McpJsonDefaults.getMapper();

    @Bean(destroyMethod = "close")
    TaskStore mcpTaskStore() {
        return new TaskStore();
    }

    @Bean(destroyMethod = "closeGracefully")
    McpServer mcpTasksServer(ToolRegistry registry, TaskStore store,
                             @Value("${spring.ai.mcp.server.name:devtools-mcp}") String name,
                             @Value("${spring.ai.mcp.server.version:0.1.0}") String version) {
        return McpServer.builder()
                .serverInfo(McpSchema.Implementation.builder(name, version).build())
                .jsonMapper(json)
                .feature(ToolsFeature.ofSync(new Tools(registry, store, json)))
                .feature(new TasksFeature(store, json))
                .build();
    }

    @Bean
    RouterFunction<ServerResponse> mcpTasksRoutes(McpServer mcpTasksServer) {
        return WebMvcModernServerTransport.builder(mcpTasksServer).jsonMapper(json).messageEndpoint(PATH).build()
                .getRouterFunction();
    }

    /** Die {@link #TOOLS} der lokalen Runtime, sofern aktiv; Aufruf als Aufgabe oder direkt. */
    record Tools(ToolRegistry registry, TaskStore store, McpJsonMapper json) implements McpSyncToolRepository {

        @Override
        public ToolsPage list(McpRequestContext ctx, String cursor) {
            return ToolsPage.of(TOOLS.stream().map(this::active).flatMap(Optional::stream)
                    .map(this::definition).toList());
        }

        @Override
        public McpSyncTool find(McpRequestContext ctx, String name) {
            return TOOLS.contains(name) ? active(name).map(cb -> McpSyncTool.of(definition(cb), (c, req) -> {
                String input = toJson(req.arguments() == null ? Map.of() : req.arguments());
                if (TasksFeature.declared(c)) {
                    return McpSyncResponse.result(store.start(() -> run(cb, input)));
                }
                return McpSyncResponse.result(run(cb, input));
            })).orElse(null) : null;
        }

        private Optional<ManagedToolCallback> active(String name) {
            return registry.localRuntime().enabledTool(name);
        }

        private McpSchema.Tool definition(ManagedToolCallback cb) {
            var d = cb.getToolDefinition();
            return McpSchema.Tool.builder(d.name(), json, d.inputSchema()).description(d.description()).build();
        }

        private static McpSchema.CallToolResult run(ManagedToolCallback cb, String input) {
            try {
                String out = ToolScope.callIn(ToolScope.LOCAL, () -> cb.call(input));
                return McpSchema.CallToolResult.builder().addContent(TaskStore.text(out)).build();
            } catch (RuntimeException e) {
                // wie am alten Endpunkt: Fehler des Tools als isError-Ergebnis, nicht als Protokollfehler
                return McpSchema.CallToolResult.builder().addContent(TaskStore.text(ManagedToolCallback.describe(e)))
                        .isError(true).build();
            }
        }

        private String toJson(Object value) {
            try {
                return json.writeValueAsString(value);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
    }
}
