package systems.grebe.devtools.mcp.cockpit;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Ein Prompt-Lauf einer Agent-Session als Zeile der Stage View: je Werkzeugart (ACP {@code ToolKind}) Dauer, Anzahl
 * und Zustand der Tool-Aufrufe. Die Spalten sind fest, damit Läufe verschiedener Agenten vergleichbar bleiben.
 */
public final class StageRun {

    /** Spalten der Stage View in Reihenfolge, Werte von ACP {@code ToolKind}. */
    public static final List<String> STAGES = List.of("read", "search", "fetch", "think", "edit", "delete", "move",
            "execute", "other");

    public enum State { RUNNING, DONE, FAILED, CANCELLED }

    /** Zusammenfassung einer Werkzeugart in diesem Lauf. */
    public record Cell(Duration duration, int count, State state) {}

    private static final class Call {
        String kind;
        final Instant start;
        Instant end;
        boolean failed;

        Call(String kind, Instant start) {
            this.kind = kind;
            this.start = start;
        }
    }

    private final int number;
    private final Instant started;
    private final String prompt;
    private final Map<String, Call> calls = new LinkedHashMap<>();
    private Instant finished;
    private String stopReason;

    public StageRun(int number, Instant started, String prompt) {
        this.number = number;
        this.started = started;
        this.prompt = prompt;
    }

    static String kind(String k) {
        return k != null && STAGES.contains(k) ? k : "other";
    }

    /** {@code tool_call} bzw. {@code tool_call_update}; {@code kind}/{@code status} dürfen fehlen ({@code null}). */
    public synchronized void tool(String id, String kind, String status, Instant now) {
        Call c = calls.computeIfAbsent(id, k -> new Call(kind(kind), now));
        if (kind != null) {
            c.kind = kind(kind);
        }
        if ("completed".equals(status) || "failed".equals(status)) {
            c.end = now;
            c.failed = "failed".equals(status);
        }
    }

    /** Lauf beendet mit ACP {@code StopReason} (end_turn, cancelled, refusal …) oder Fehlertext. */
    public synchronized void finish(String reason, Instant now) {
        if (finished != null) {
            return; // z.B. erst beendet, dann meldet die geschlossene Verbindung noch einen Fehler
        }
        finished = now;
        stopReason = reason;
        calls.values().stream().filter(c -> c.end == null).forEach(c -> c.end = now);
    }

    public synchronized Map<String, Cell> cells(Instant now) {
        Map<String, Cell> out = new LinkedHashMap<>();
        for (String stage : STAGES) {
            List<Call> of = calls.values().stream().filter(c -> c.kind.equals(stage)).toList();
            if (of.isEmpty()) {
                continue;
            }
            Duration d = of.stream().map(c -> Duration.between(c.start, c.end == null ? now : c.end))
                    .reduce(Duration.ZERO, Duration::plus);
            State s = of.stream().anyMatch(c -> c.failed) ? State.FAILED
                    : of.stream().anyMatch(c -> c.end == null) ? State.RUNNING : State.DONE;
            out.put(stage, new Cell(d, of.size(), s));
        }
        return out;
    }

    public synchronized State state() {
        if (finished == null) {
            return State.RUNNING;
        }
        if ("cancelled".equals(stopReason)) {
            return State.CANCELLED;
        }
        return "end_turn".equals(stopReason) ? State.DONE : State.FAILED;
    }

    public synchronized Duration duration(Instant now) {
        return Duration.between(started, finished == null ? now : finished);
    }

    public int number() {
        return number;
    }

    public Instant started() {
        return started;
    }

    public String prompt() {
        return prompt;
    }

    public synchronized String stopReason() {
        return stopReason;
    }

    /** Durchschnittliche Dauer je Werkzeugart über alle Läufe, in denen sie vorkam (Kopfzeile der Stage View). */
    public static Map<String, Duration> averages(List<StageRun> runs, Instant now) {
        Map<String, Duration> avg = new LinkedHashMap<>();
        for (String stage : STAGES) {
            List<Duration> ds = runs.stream().map(r -> r.cells(now).get(stage)).filter(c -> c != null)
                    .map(Cell::duration).toList();
            if (!ds.isEmpty()) {
                avg.put(stage, ds.stream().reduce(Duration.ZERO, Duration::plus).dividedBy(ds.size()));
            }
        }
        return avg;
    }
}
