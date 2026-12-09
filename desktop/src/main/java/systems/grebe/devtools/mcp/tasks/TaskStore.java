package systems.grebe.devtools.mcp.tasks;

import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.modelcontextprotocol.modern.McpSchema;

/**
 * Aufgaben der MCP-Tasks-Erweiterung ({@value #EXTENSION}, Spezifikation 2026-07-28): ein Tool-Aufruf läuft im
 * Hintergrund, der Client fragt mit {@code tasks/get} nach. Hält die Aufgaben im Speicher, bis ihre Lebensdauer
 * abgelaufen ist.
 *
 * <p>shortcut: nur im Speicher – nach einem Neustart der App sind laufende Aufgaben weg (Client bekommt „Task not
 * found“); auf eine Ablage umstellen, wenn Builds einen Neustart überleben sollen.
 */
public final class TaskStore implements AutoCloseable {

    public static final String EXTENSION = "io.modelcontextprotocol/tasks";
    static final long TTL_MS = 6 * 60 * 60 * 1000L;
    static final long POLL_INTERVAL_MS = 2000L;

    public enum Status {
        // input_required und failed (Spezifikation) kommen hier nicht vor: Builds fragen nichts nach, Tool-Fehler sind completed
        working, completed, cancelled;

        boolean terminal() {
            return this != working;
        }
    }

    /**
     * Antwort für {@code tools/call} ({@code resultType: "task"}) und {@code tasks/get} ({@code "complete"}): die Felder
     * der Aufgabe, bei {@code completed} mit {@code result}.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TaskResult(String resultType, String taskId, Status status, String statusMessage, String createdAt,
                             String lastUpdatedAt, @JsonInclude(JsonInclude.Include.ALWAYS) Long ttlMs,
                             Long pollIntervalMs, McpSchema.CallToolResult result, Map<String, Object> error,
                             Map<String, Object> meta) implements McpSchema.CallToolOutcome {
    }

    /** Leere Bestätigung für {@code tasks/cancel} und {@code tasks/update}. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Ack(String resultType, Map<String, Object> meta) implements McpSchema.Result {
        static final Ack COMPLETE = new Ack(McpSchema.ResultType.COMPLETE, null);
    }

    private static final class Task {
        final String id = UUID.randomUUID().toString(); // SecureRandom: nicht zu erraten
        final Instant created;
        volatile Instant updated;
        volatile Status status = Status.working;
        volatile McpSchema.CallToolResult result;
        volatile Future<?> run;

        Task(Instant now) {
            this.created = now;
            this.updated = now;
        }
    }

    private final Map<String, Task> tasks = new ConcurrentHashMap<>();
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();
    private final Clock clock;

    public TaskStore() {
        this(Clock.systemUTC());
    }

    TaskStore(Clock clock) {
        this.clock = clock;
    }

    /** Legt die Aufgabe an (vor der Antwort abrufbar, wie die Spezifikation verlangt) und startet {@code work}. */
    public TaskResult start(Supplier<McpSchema.CallToolResult> work) {
        purge();
        Task task = new Task(clock.instant());
        tasks.put(task.id, task);
        task.run = executor.submit(() -> {
            McpSchema.CallToolResult r;
            try {
                r = work.get();
            } catch (RuntimeException e) {
                // Fehler des Tools sind laut Spezifikation completed mit isError, nicht failed
                r = McpSchema.CallToolResult.builder().addContent(text(String.valueOf(e.getMessage())))
                        .isError(true).build();
            }
            finish(task, Status.completed, r);
        });
        return view(task, "task");
    }

    /** Stand der Aufgabe für {@code tasks/get}; {@code null}, wenn unbekannt oder abgelaufen. */
    public TaskResult get(String id) {
        purge();
        Task task = id == null ? null : tasks.get(id);
        return task == null ? null : view(task, McpSchema.ResultType.COMPLETE);
    }

    /** Bricht die Aufgabe ab (kooperativ: unterbricht den Build-Thread); {@code false}, wenn unbekannt. */
    public boolean cancel(String id) {
        purge();
        Task task = id == null ? null : tasks.get(id);
        if (task == null) {
            return false;
        }
        if (finish(task, Status.cancelled, null) && task.run != null) {
            task.run.cancel(true);
        }
        return true;
    }

    /** Setzt den Endzustand, wenn die Aufgabe noch läuft; ein späteres Ergebnis nach Abbruch wird verworfen. */
    private synchronized boolean finish(Task task, Status status, McpSchema.CallToolResult result) {
        if (task.status.terminal()) {
            return false;
        }
        task.result = result;
        task.status = status;
        task.updated = clock.instant();
        return true;
    }

    private void purge() {
        Instant now = clock.instant();
        tasks.values().removeIf(t -> t.status.terminal() && t.created.plusMillis(TTL_MS).isBefore(now));
    }

    private static TaskResult view(Task t, String resultType) {
        Status status = t.status;
        return new TaskResult(resultType, t.id, status, null, t.created.toString(), t.updated.toString(), TTL_MS,
                POLL_INTERVAL_MS, status == Status.completed ? t.result : null, null, null);
    }

    static McpSchema.TextContent text(String s) {
        return new McpSchema.TextContent(null, s, null);
    }

    @Override
    public void close() {
        executor.shutdownNow();
    }
}
