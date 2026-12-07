package systems.grebe.devtools.mcp.cockpit;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Eine ACP-Session mit einem Agenten: Verlauf, Prompt-Läufe ({@link StageRun}) und Freigaben. Ohne UI; Änderungen
 * meldet {@code onChange} (aus beliebigem Thread).
 */
public final class AgentSession implements AutoCloseable {

    /**
     * Ein konfigurierter Agent.
     *
     * @param claudeCode {@code true} = eingebauter {@link ClaudeCodeAgent}, {@code command} startet die claude-CLI;
     *                   {@code false} = {@code command} startet einen ACP-Agenten über stdio
     */
    public record Agent(String name, List<String> command, boolean claudeCode) {}

    /** Wie der Agent den MCP-Server dieser App erreicht. */
    public record DevtoolsMcp(String url, String token, String java, Path bridgeJar) {

        /** {@code mcpServers} für {@code session/new}: HTTP, wenn der Agent es kann, sonst die stdio-Bridge. */
        ArrayNode toAcp(boolean agentHasHttp) {
            ArrayNode list = AcpConnection.JSON.createArrayNode();
            if (agentHasHttp) {
                ObjectNode s = list.addObject().put("type", "http").put("name", "devtools").put("url", url);
                ArrayNode headers = s.putArray("headers");
                if (!token.isBlank()) {
                    headers.addObject().put("name", "Authorization").put("value", "Bearer " + token);
                }
            } else if (bridgeJar != null && Files.isRegularFile(bridgeJar)) { // stdio muss jeder Agent können
                ObjectNode s = list.addObject().put("name", "devtools").put("command", java);
                s.putArray("args").add("-jar").add(bridgeJar.toString()).add("stdio");
                s.putArray("env");
            }
            return list;
        }
    }

    /**
     * Modell und Effort für die Session; leer = Standard des Agenten. Gehen als {@code _meta.devtools} an
     * {@code session/new} – ACP-Agenten, die das nicht kennen, ignorieren es; {@link ClaudeCodeAgent} macht daraus
     * {@code --model}/{@code --effort}.
     */
    public record Options(String model, String effort) {
        public static final Options DEFAULT = new Options("", "");

        public Options {
            model = model == null ? "" : model.strip();
            effort = effort == null ? "" : effort.strip();
        }

        @Override
        public String toString() {
            return model.isEmpty() && effort.isEmpty() ? "" : (model.isEmpty() ? "Standardmodell" : model)
                    + (effort.isEmpty() ? "" : " · " + effort);
        }
    }

    public record PermissionOption(String id, String name, String kind) {}

    public record PermissionRequest(String title, List<PermissionOption> options) {}

    /** Eintrag im Verlauf. */
    public record Entry(Kind kind, String text) {
        public enum Kind { USER, AGENT, THOUGHT, TOOL, FAILED, INFO }
    }

    private final Agent agent;
    private final Path cwd;
    private final Options options;
    private final Clock clock;
    private final Function<PermissionRequest, CompletableFuture<String>> permissions;
    private final Runnable onChange;
    private final List<Entry> transcript = new ArrayList<>();
    private final List<StageRun> runs = new ArrayList<>();
    private final java.util.Map<String, String> toolTitles = new java.util.concurrent.ConcurrentHashMap<>();
    private AcpConnection client;
    private String sessionId;

    /**
     * @param permissions fragt den Nutzer; liefert die gewählte {@code optionId} oder {@code null} = abgelehnt/abgebrochen
     */
    public AgentSession(Agent agent, Path cwd, Options options, Clock clock,
                        Function<PermissionRequest, CompletableFuture<String>> permissions, Runnable onChange) {
        this.agent = agent;
        this.cwd = cwd;
        this.options = options;
        this.clock = clock;
        this.permissions = permissions;
        this.onChange = onChange;
    }

    /** Startet den Agenten und legt die Session an (blockiert, nicht im FX-Thread aufrufen). */
    public void connect(DevtoolsMcp mcp) throws Exception {
        connect(agent.claudeCode() ? ClaudeCodeAgent.inProcess(agent.command(), handler())
                : AcpConnection.start(agent.command(), cwd, handler()), mcp);
    }

    void connect(AcpConnection c, DevtoolsMcp mcp) {
        client = c;
        JsonNode init = await(client.call("initialize", Map.of("protocolVersion", 1,
                "clientCapabilities", Map.of("fs", Map.of("readTextFile", false, "writeTextFile", false),
                        "terminal", false),
                "clientInfo", Map.of("name", "devtools-mcp", "version", "1"))));
        boolean http = init.path("agentCapabilities").path("mcpCapabilities").path("http").asBoolean(false);
        Map<String, Object> params = Map.of("cwd", cwd.toAbsolutePath().toString(), "mcpServers", mcp.toAcp(http),
                "_meta", Map.of("devtools", Map.of("model", options.model(), "effort", options.effort())));
        JsonNode created;
        try {
            created = await(client.call("session/new", params));
        } catch (AcpConnection.AcpError e) {
            JsonNode methods = init.path("authMethods");
            if (methods.isEmpty()) {
                throw e;
            }
            // shortcut: immer die erste Anmeldeart des Agenten, Auswahl in der UI erst wenn ein Agent mehrere braucht
            await(client.call("authenticate", Map.of("methodId", methods.get(0).path("id").asString())));
            created = await(client.call("session/new", params));
        }
        sessionId = created.path("sessionId").asString();
        add(new Entry(Entry.Kind.INFO, agent.name() + " verbunden · " + cwd
                + (mcp.toAcp(http).isEmpty() ? " · ohne DevTools-MCP" : " · DevTools-MCP " + (http ? "(HTTP)" : "(stdio)"))));
    }

    /** Sendet einen Prompt; das Future endet mit dem Lauf. */
    public CompletableFuture<StageRun> prompt(String text) {
        StageRun run;
        synchronized (this) {
            run = new StageRun(runs.size() + 1, clock.instant(), text);
            runs.add(run);
        }
        add(new Entry(Entry.Kind.USER, text));
        return client.call("session/prompt", Map.of("sessionId", sessionId,
                        "prompt", List.of(Map.of("type", "text", "text", text))))
                .handle((r, e) -> {
                    run.finish(e != null ? "error" : r.path("stopReason").asString("end_turn"), clock.instant());
                    if (e != null) {
                        add(new Entry(Entry.Kind.INFO, "Fehler: " + rootMessage(e)));
                    }
                    onChange.run();
                    return run;
                });
    }

    public void cancel() {
        if (client != null && sessionId != null) {
            client.notify("session/cancel", Map.of("sessionId", sessionId));
        }
    }

    AcpConnection.Handler handler() {
        return new AcpConnection.Handler() {
            @Override
            public void notification(String method, JsonNode params) {
                if ("session/update".equals(method)) {
                    update(params.path("update"));
                }
            }

            @Override
            public CompletableFuture<JsonNode> request(String method, JsonNode params) {
                if (!"session/request_permission".equals(method)) {
                    throw new AcpConnection.AcpError(-32601, "Methode nicht unterstützt: " + method);
                }
                List<PermissionOption> options = new ArrayList<>();
                params.path("options").forEach(o -> options.add(new PermissionOption(o.path("optionId").asString(),
                        o.path("name").asString(), o.path("kind").asString())));
                String title = params.path("toolCall").path("title").asString("Werkzeug");
                return permissions.apply(new PermissionRequest(title, options)).thenApply(id -> {
                    ObjectNode outcome = AcpConnection.JSON.createObjectNode();
                    ObjectNode o = outcome.putObject("outcome");
                    if (id == null) {
                        o.put("outcome", "cancelled");
                    } else {
                        o.put("outcome", "selected").put("optionId", id);
                    }
                    String chosen = options.stream().filter(opt -> opt.id().equals(id)).map(PermissionOption::name)
                            .findFirst().orElse("abgelehnt");
                    add(new Entry(Entry.Kind.INFO, "Freigabe „" + title + "“: " + chosen));
                    return outcome;
                });
            }
        };
    }

    void update(JsonNode u) {
        String type = u.path("sessionUpdate").asString("");
        switch (type) {
            case "agent_message_chunk" -> append(Entry.Kind.AGENT, u.path("content").path("text").asString(""));
            case "agent_thought_chunk" -> append(Entry.Kind.THOUGHT, u.path("content").path("text").asString(""));
            case "tool_call", "tool_call_update" -> {
                StageRun run = currentRun();
                String status = u.path("status").asString(null);
                if (run != null) {
                    run.tool(u.path("toolCallId").asString(), u.path("kind").asString(null), status, clock.instant());
                }
                String id = u.path("toolCallId").asString();
                if (u.hasNonNull("title")) {
                    toolTitles.put(id, u.path("title").asString());
                }
                if ("tool_call".equals(type)) {
                    add(new Entry(Entry.Kind.TOOL, toolTitles.getOrDefault(id, id)));
                    return;
                }
                if ("failed".equals(status)) {
                    String reason = failureText(u.path("content"));
                    add(new Entry(Entry.Kind.FAILED, toolTitles.getOrDefault(id, id) + " – fehlgeschlagen"
                            + (reason.isEmpty() ? "" : ": " + reason)));
                    return;
                }
            }
            default -> {
                // plan, available_commands_update, current_mode_update …: für Verlauf und Stage View nicht nötig
            }
        }
        onChange.run();
    }

    /** Erster Text aus dem ACP-{@code ToolCallContent} eines Fehlschlags, gekürzt. */
    static String failureText(JsonNode content) {
        for (JsonNode c : content) {
            String text = c.path("content").path("text").asString("").strip().replace('\n', ' ');
            if (!text.isEmpty()) {
                return text.length() > 300 ? text.substring(0, 300) + "…" : text;
            }
        }
        return "";
    }

    private synchronized StageRun currentRun() {
        return runs.isEmpty() ? null : runs.getLast();
    }

    private void append(Entry.Kind kind, String text) {
        synchronized (this) {
            if (!transcript.isEmpty() && transcript.getLast().kind() == kind) {
                transcript.set(transcript.size() - 1, new Entry(kind, transcript.getLast().text() + text));
            } else {
                transcript.add(new Entry(kind, text));
            }
        }
    }

    private void add(Entry e) {
        synchronized (this) {
            transcript.add(e);
        }
        onChange.run();
    }

    public synchronized List<Entry> transcript() {
        return List.copyOf(transcript);
    }

    public synchronized List<StageRun> runs() {
        return List.copyOf(runs);
    }

    public Agent agent() {
        return agent;
    }

    public Path cwd() {
        return cwd;
    }

    public boolean alive() {
        return client != null && client.alive();
    }

    public Options options() {
        return options;
    }

    private static JsonNode await(CompletableFuture<JsonNode> f) {
        try {
            return f.get(2, TimeUnit.MINUTES);
        } catch (java.util.concurrent.ExecutionException e) {
            if (e.getCause() instanceof RuntimeException r) {
                throw r;
            }
            throw new CompletionException(e.getCause());
        } catch (Exception e) {
            throw new CompletionException(e);
        }
    }

    private static String rootMessage(Throwable e) {
        while (e.getCause() != null && e instanceof CompletionException) {
            e = e.getCause();
        }
        return String.valueOf(e.getMessage());
    }

    @Override
    public void close() {
        boolean wasAlive = alive();
        cancel();
        runs().stream().filter(r -> r.state() == StageRun.State.RUNNING)
                .forEach(r -> r.finish("cancelled", clock.instant()));
        if (client != null) {
            client.close();
        }
        if (wasAlive) {
            add(new Entry(Entry.Kind.INFO, "Session beendet"));
        }
    }
}
