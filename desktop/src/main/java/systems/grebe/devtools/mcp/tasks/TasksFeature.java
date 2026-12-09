package systems.grebe.devtools.mcp.tasks;

import java.util.Map;
import java.util.Set;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.modern.McpException;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.server.McpAsyncResponse;
import io.modelcontextprotocol.modern.server.McpFeature;
import io.modelcontextprotocol.modern.server.McpRequestContext;
import reactor.core.publisher.Mono;

/**
 * {@code tasks/get}, {@code tasks/update} und {@code tasks/cancel} der Tasks-Erweiterung; meldet die Erweiterung in
 * {@code server/discover} an.
 */
final class TasksFeature implements McpFeature {

    private static final TypeRef<Map<String, Object>> MAP = new TypeRef<>() {
    };

    private final TaskStore store;
    private final McpJsonMapper json;

    TasksFeature(TaskStore store, McpJsonMapper json) {
        this.store = store;
        this.json = json;
    }

    /** Ob der Client die Erweiterung bei diesem Request angemeldet hat. */
    static boolean declared(McpRequestContext ctx) {
        Map<String, Map<String, Object>> ext = ctx.clientCapabilities().extensions();
        return ext != null && ext.containsKey(TaskStore.EXTENSION);
    }

    @Override
    public Set<String> methods() {
        return Set.of("tasks/get", "tasks/update", "tasks/cancel");
    }

    @Override
    public void capabilities(McpSchema.ServerCapabilities.Builder builder) {
        builder.extension(TaskStore.EXTENSION, Map.of());
    }

    @Override
    public Mono<McpAsyncResponse<McpSchema.Result>> handle(McpRequestContext ctx, Object params) {
        return Mono.fromCallable(() -> McpAsyncResponse.result(answer(ctx, params)));
    }

    private McpSchema.Result answer(McpRequestContext ctx, Object params) {
        if (!declared(ctx)) {
            throw McpException.missingClientCapability(McpSchema.ClientCapabilities.builder()
                    .extensions(Map.of(TaskStore.EXTENSION, Map.of())).build());
        }
        Map<String, Object> p = params == null ? Map.of() : json.convertValue(params, MAP);
        String id = p.get("taskId") instanceof String s ? s : null;
        switch (ctx.method()) {
            case "tasks/get" -> {
                TaskStore.TaskResult task = store.get(id);
                if (task == null) {
                    throw McpException.invalidParams("Failed to retrieve task: Task not found");
                }
                return task;
            }
            case "tasks/cancel" -> {
                if (!store.cancel(id)) {
                    throw McpException.invalidParams("Failed to cancel task: Task not found");
                }
                return TaskStore.Ack.COMPLETE;
            }
            default -> {
                // tasks/update: Build-Tasks fragen nie nach (kein input_required) – Antworten werden ignoriert
                if (store.get(id) == null) {
                    throw McpException.invalidParams("Failed to update task: Task not found");
                }
                return TaskStore.Ack.COMPLETE;
            }
        }
    }
}
