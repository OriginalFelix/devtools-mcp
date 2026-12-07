package systems.grebe.devtools.mcp.cockpit;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.Pipe;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Eingebauter ACP-Agent für Claude Code, ohne Node-Adapter: übersetzt ACP in das stream-json-Protokoll der
 * {@code claude}-CLI ({@code -p --input-format stream-json --output-format stream-json}) und zurück. Freigaben fragt
 * die CLI über stdin/stdout an ({@code --permission-prompt-tool stdio}, {@code can_use_tool}), der Agent reicht sie als
 * {@code session/request_permission} an das Cockpit weiter. Läuft im Prozess der App; zum Cockpit hin ist es eine
 * normale ACP-Verbindung.
 */
public final class ClaudeCodeAgent {

    private static final Logger LOG = LoggerFactory.getLogger(ClaudeCodeAgent.class);

    /** Laufende CLI: ihre Ausgabe, ihre Eingabe, beenden. */
    public interface Cli extends AutoCloseable {
        InputStream stdout();

        OutputStream stdin();

        @Override
        void close();
    }

    /** Startet die CLI (in Tests ersetzbar). */
    public interface Launcher {
        Cli start(List<String> command, Path cwd) throws IOException;
    }

    private final List<String> command;
    private final Launcher launcher;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private AcpConnection client;

    ClaudeCodeAgent(List<String> command, Launcher launcher) {
        this.command = command;
        this.launcher = launcher;
    }

    /**
     * Startet den Agenten im selben Prozess und liefert die Cockpit-Seite der Verbindung.
     *
     * @param command Aufruf der CLI, z.B. {@code [claude]} oder {@code [claude, --model, sonnet]}
     */
    public static AcpConnection inProcess(List<String> command, AcpConnection.Handler cockpit) throws IOException {
        return inProcess(command, ClaudeCodeAgent::startProcess, cockpit);
    }

    static AcpConnection inProcess(List<String> command, Launcher launcher, AcpConnection.Handler cockpit)
            throws IOException {
        Pipe toAgent = Pipe.open();
        Pipe toCockpit = Pipe.open();
        ClaudeCodeAgent agent = new ClaudeCodeAgent(command, launcher);
        agent.client = AcpConnection.connect(Channels.newInputStream(toAgent.source()),
                Channels.newOutputStream(toCockpit.sink()), agent.handler());
        agent.client.closed.thenRun(agent::shutdown);
        return AcpConnection.connect(Channels.newInputStream(toCockpit.source()),
                Channels.newOutputStream(toAgent.sink()), cockpit);
    }

    private AcpConnection.Handler handler() {
        return new AcpConnection.Handler() {
            @Override
            public void notification(String method, JsonNode params) {
                if ("session/cancel".equals(method)) {
                    Session s = sessions.get(params.path("sessionId").asString());
                    if (s != null) {
                        s.cancel();
                    }
                }
            }

            @Override
            public CompletableFuture<JsonNode> request(String method, JsonNode params) {
                return switch (method) {
                    case "initialize" -> CompletableFuture.completedFuture(AcpConnection.JSON.readTree("""
                            {"protocolVersion":1,"agentCapabilities":{"loadSession":false,
                             "promptCapabilities":{},"mcpCapabilities":{"http":true,"sse":false}},"authMethods":[]}"""));
                    case "session/new" -> CompletableFuture.completedFuture(newSession(params));
                    case "session/prompt" -> session(params).prompt(text(params.path("prompt")));
                    default -> throw new AcpConnection.AcpError(-32601, "Methode nicht unterstützt: " + method);
                };
            }
        };
    }

    private Session session(JsonNode params) {
        Session s = sessions.get(params.path("sessionId").asString());
        if (s == null) {
            throw new AcpConnection.AcpError(-32602, "Unbekannte Session");
        }
        return s;
    }

    private JsonNode newSession(JsonNode params) {
        Path cwd = Path.of(params.path("cwd").asString("."));
        List<String> cmd = new ArrayList<>(command);
        JsonNode opts = params.path("_meta").path("devtools");
        for (String option : List.of("model", "effort")) {
            String value = opts.path(option).asString("").strip();
            if (!value.isEmpty()) {
                cmd.addAll(List.of("--" + option, value));
            }
        }
        cmd.addAll(List.of("-p", "--input-format", "stream-json", "--output-format", "stream-json", "--verbose",
                "--permission-prompt-tool", "stdio")); // ohne fragt die CLI nicht, sondern lehnt ab
        ObjectNode mcp = mcpConfig(params.path("mcpServers"));
        if (!mcp.path("mcpServers").isEmpty()) {
            cmd.addAll(List.of("--mcp-config", mcp.toString())); // zuletzt: --mcp-config nimmt mehrere Werte
        }
        Cli cli;
        try {
            cli = launcher.start(cmd, cwd);
        } catch (IOException e) {
            throw new AcpConnection.AcpError(-32603, "claude konnte nicht gestartet werden: " + e.getMessage());
        }
        String id = UUID.randomUUID().toString();
        Session s = new Session(id, cli);
        sessions.put(id, s);
        Thread.ofVirtual().name("claude-out").start(s::readLoop);
        // Steuerprotokoll der CLI einschalten, wie es das Agent SDK tut
        s.write(Map.of("type", "control_request", "request_id", UUID.randomUUID().toString(),
                "request", Map.of("subtype", "initialize")));
        return AcpConnection.JSON.createObjectNode().put("sessionId", id);
    }

    /** ACP-{@code mcpServers} → {@code --mcp-config} der CLI. */
    static ObjectNode mcpConfig(JsonNode servers) {
        ObjectNode root = AcpConnection.JSON.createObjectNode();
        ObjectNode out = root.putObject("mcpServers");
        for (JsonNode s : servers) {
            ObjectNode e = out.putObject(s.path("name").asString("mcp"));
            if (s.has("url")) {
                e.put("type", s.path("type").asString("http")).put("url", s.path("url").asString());
                ObjectNode headers = e.putObject("headers");
                s.path("headers").forEach(h -> headers.put(h.path("name").asString(), h.path("value").asString()));
            } else {
                e.put("command", s.path("command").asString());
                e.set("args", s.path("args"));
                ObjectNode env = e.putObject("env");
                s.path("env").forEach(v -> env.put(v.path("name").asString(), v.path("value").asString()));
            }
        }
        return root;
    }

    private static String text(JsonNode prompt) {
        StringBuilder sb = new StringBuilder();
        prompt.forEach(b -> {
            if ("text".equals(b.path("type").asString())) {
                sb.append(b.path("text").asString());
            } else if ("resource_link".equals(b.path("type").asString())) {
                sb.append("\n@").append(b.path("uri").asString());
            }
        });
        return sb.toString();
    }

    /**
     * Regeln für „immer erlauben“: die {@code addRules}-Vorschläge der CLI mit dem gewählten Geltungsbereich –
     * {@code session} (nur diese Session) oder {@code localSettings} (dauerhaft in {@code .claude/settings.local.json}
     * des Projekts). Andere Vorschläge (z.B. Moduswechsel) nicht. Ohne Vorschlag gilt die Regel für das ganze Werkzeug.
     */
    static List<JsonNode> rules(String tool, JsonNode suggestions, String destination) {
        List<JsonNode> rules = new ArrayList<>();
        for (JsonNode s : suggestions) {
            if ("addRules".equals(s.path("type").asString())) {
                rules.add(((ObjectNode) s.deepCopy()).put("destination", destination));
            }
        }
        if (rules.isEmpty()) {
            ObjectNode rule = AcpConnection.JSON.createObjectNode().put("type", "addRules").put("behavior", "allow")
                    .put("destination", destination);
            rule.putArray("rules").addObject().put("toolName", tool);
            rules.add(rule);
        }
        return rules;
    }

    /** Lesbare Form, z.B. {@code Bash(touch a *)} oder {@code mcp__devtools__ticket_get}. */
    static String ruleLabel(List<JsonNode> rules) {
        List<String> labels = new ArrayList<>();
        rules.forEach(s -> s.path("rules").forEach(r -> labels.add(r.path("toolName").asString()
                + (r.hasNonNull("ruleContent") ? "(" + r.path("ruleContent").asString() + ")" : ""))));
        return String.join(", ", labels);
    }

    /** Inhalt eines {@code tool_result}: Text oder Liste von Blöcken. */
    static String resultText(JsonNode content) {
        if (content.isString()) {
            return content.asString();
        }
        StringBuilder sb = new StringBuilder();
        content.forEach(b -> sb.append(b.path("text").asString("")));
        return sb.toString();
    }

    /** Werkzeug der CLI → ACP {@code ToolKind} (Spalte der Stage View). */
    static String kind(String tool) {
        return switch (tool) {
            case "Read", "NotebookRead" -> "read";
            case "Grep", "Glob", "LS", "ToolSearch" -> "search";
            case "WebFetch", "WebSearch" -> "fetch";
            case "Edit", "MultiEdit", "Write", "NotebookEdit" -> "edit";
            case "Bash", "BashOutput", "KillShell", "KillBash" -> "execute";
            case "TodoWrite", "ExitPlanMode" -> "think";
            default -> "other";
        };
    }

    /** Kurzer Titel: Werkzeug und das Wichtigste aus der Eingabe. */
    static String title(String tool, JsonNode input) {
        String detail = input.path(switch (tool) {
            case "Bash" -> "command";
            case "Read", "Edit", "MultiEdit", "Write", "NotebookEdit" -> "file_path";
            case "Grep", "Glob" -> "pattern";
            case "WebFetch" -> "url";
            case "WebSearch" -> "query";
            case "Task", "Agent" -> "description";
            default -> "";
        }).asString("");
        detail = detail.replace('\n', ' ');
        return detail.isEmpty() ? tool : tool + " " + (detail.length() > 80 ? detail.substring(0, 80) + "…" : detail);
    }

    private void shutdown() {
        sessions.values().forEach(s -> s.cli.close());
        sessions.clear();
    }

    private static Cli startProcess(List<String> command, Path cwd) throws IOException {
        Process p = new ProcessBuilder(command).directory(cwd.toFile()).start();
        Thread.ofVirtual().name("claude-err").start(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getErrorStream(), StandardCharsets.UTF_8))) {
                r.lines().forEach(l -> LOG.debug("[claude] {}", l));
            } catch (IOException ignored) {
                // beendet
            }
        });
        return new Cli() {
            @Override
            public InputStream stdout() {
                return p.getInputStream();
            }

            @Override
            public OutputStream stdin() {
                return p.getOutputStream();
            }

            @Override
            public void close() {
                p.descendants().forEach(ProcessHandle::destroy);
                p.destroy();
            }
        };
    }

    /** Eine ACP-Session = eine laufende CLI im Streaming-Modus (bleibt für weitere Prompts offen). */
    private final class Session {
        private final String id;
        private final Cli cli;
        private volatile CompletableFuture<JsonNode> turn;
        private volatile boolean cancelled;

        Session(String id, Cli cli) {
            this.id = id;
            this.cli = cli;
        }

        CompletableFuture<JsonNode> prompt(String text) {
            if (turn != null && !turn.isDone()) {
                throw new AcpConnection.AcpError(-32603, "Es läuft schon ein Auftrag");
            }
            cancelled = false;
            turn = new CompletableFuture<>();
            write(Map.of("type", "user", "message", Map.of("role", "user",
                    "content", List.of(Map.of("type", "text", "text", text)))));
            return turn;
        }

        void cancel() {
            cancelled = true;
            write(Map.of("type", "control_request", "request_id", UUID.randomUUID().toString(),
                    "request", Map.of("subtype", "interrupt")));
        }

        synchronized void write(Object msg) {
            try {
                OutputStream in = cli.stdin();
                in.write((AcpConnection.JSON.writeValueAsString(msg) + "\n").getBytes(StandardCharsets.UTF_8));
                in.flush();
            } catch (IOException e) {
                fail("claude nimmt keine Eingaben mehr an: " + e.getMessage());
            }
        }

        void readLoop() {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(cli.stdout(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (line.isBlank()) {
                        continue;
                    }
                    try {
                        handle(AcpConnection.JSON.readTree(line));
                    } catch (RuntimeException e) {
                        LOG.warn("Ausgabe von claude nicht verarbeitet: {}", line, e);
                    }
                }
            } catch (IOException e) {
                LOG.debug("claude-Ausgabe beendet: {}", e.getMessage());
            }
            fail("claude wurde beendet");
            sessions.remove(id);
        }

        private void fail(String message) {
            CompletableFuture<JsonNode> t = turn;
            if (t != null) {
                t.completeExceptionally(new AcpConnection.AcpError(-32603, message));
            }
        }

        void handle(JsonNode m) {
            switch (m.path("type").asString("")) {
                case "assistant" -> m.path("message").path("content").forEach(this::assistantBlock);
                case "user" -> m.path("message").path("content").forEach(b -> {
                    if ("tool_result".equals(b.path("type").asString())) {
                        boolean error = b.path("is_error").asBoolean(false);
                        Map<String, Object> u = new java.util.LinkedHashMap<>(Map.of("sessionUpdate", "tool_call_update",
                                "toolCallId", b.path("tool_use_id").asString(), "status", error ? "failed" : "completed"));
                        if (error) { // Grund im Cockpit zeigen
                            u.put("content", List.of(Map.of("type", "content",
                                    "content", Map.of("type", "text", "text", resultText(b.path("content"))))));
                        }
                        update(u);
                    }
                });
                case "result" -> {
                    CompletableFuture<JsonNode> t = turn;
                    if (t == null) {
                        return;
                    }
                    String subtype = m.path("subtype").asString("");
                    if (cancelled) {
                        t.complete(stop("cancelled"));
                    } else if ("error_max_turns".equals(subtype)) {
                        t.complete(stop("max_turn_requests"));
                    } else if (m.path("is_error").asBoolean(false) || !"success".equals(subtype)) {
                        t.completeExceptionally(new AcpConnection.AcpError(-32603,
                                m.path("result").asString(subtype.isEmpty() ? "Fehler" : subtype)));
                    } else {
                        t.complete(stop("end_turn"));
                    }
                }
                case "control_request" -> {
                    JsonNode req = m.path("request");
                    if ("can_use_tool".equals(req.path("subtype").asString())) {
                        askPermission(m.path("request_id").asString(), req);
                    } else {
                        controlResponse(m.path("request_id").asString(), Map.of());
                    }
                }
                default -> {
                    // system, control_response, stream_event …: nichts weiterzugeben
                }
            }
        }

        private void assistantBlock(JsonNode b) {
            String type = b.path("type").asString("");
            if (("text".equals(type) || "thinking".equals(type)) && b.path(type).asString("").isEmpty()) {
                return; // Denkblöcke kommen oft nur mit Signatur, ohne Text
            }
            switch (type) {
                case "text" -> update(Map.of("sessionUpdate", "agent_message_chunk",
                        "content", Map.of("type", "text", "text", b.path("text").asString(""))));
                case "thinking" -> update(Map.of("sessionUpdate", "agent_thought_chunk",
                        "content", Map.of("type", "text", "text", b.path("thinking").asString(""))));
                case "tool_use" -> {
                    String tool = b.path("name").asString("");
                    update(Map.of("sessionUpdate", "tool_call", "toolCallId", b.path("id").asString(),
                            "title", title(tool, b.path("input")), "kind", kind(tool), "status", "in_progress",
                            "rawInput", b.path("input")));
                }
                default -> {
                    // weitere Blockarten zeigt das Cockpit nicht
                }
            }
        }

        private void askPermission(String requestId, JsonNode req) {
            String tool = req.path("tool_name").asString("");
            JsonNode input = req.path("input");
            String toolCallId = req.path("tool_use_id").asString(requestId);
            List<JsonNode> rules = rules(tool, req.path("permission_suggestions"), "session");
            List<JsonNode> projectRules = rules(tool, req.path("permission_suggestions"), "localSettings");
            client.call("session/request_permission", Map.of("sessionId", id,
                            "toolCall", Map.of("toolCallId", toolCallId, "title", title(tool, input), "kind", kind(tool),
                                    "rawInput", input),
                            "options", List.of(
                                    Map.of("optionId", "allow", "name", "Erlauben", "kind", "allow_once"),
                                    Map.of("optionId", "always", "name", "Immer erlauben: " + ruleLabel(rules)
                                            + " (diese Session)", "kind", "allow_always"),
                                    Map.of("optionId", "always_project", "name", "Dauerhaft erlauben: "
                                            + ruleLabel(projectRules) + " (Projekt, .claude/settings.local.json)",
                                            "kind", "allow_always"),
                                    Map.of("optionId", "reject", "name", "Ablehnen", "kind", "reject_once"))))
                    .whenComplete((r, e) -> {
                        String choice = e == null ? r.path("outcome").path("optionId").asString("") : "";
                        controlResponse(requestId, switch (choice) {
                            case "allow" -> Map.of("behavior", "allow", "updatedInput", input);
                            case "always" -> Map.of("behavior", "allow", "updatedInput", input,
                                    "updatedPermissions", rules);
                            case "always_project" -> Map.of("behavior", "allow", "updatedInput", input,
                                    "updatedPermissions", projectRules);
                            default -> Map.of("behavior", "deny", "message", "Vom Nutzer im Cockpit abgelehnt.");
                        });
                    });
        }

        private void controlResponse(String requestId, Object response) {
            write(Map.of("type", "control_response", "response",
                    Map.of("subtype", "success", "request_id", requestId, "response", response)));
        }

        private void update(Map<String, Object> update) {
            client.notify("session/update", Map.of("sessionId", id, "update", update));
        }

        private JsonNode stop(String reason) {
            return AcpConnection.JSON.createObjectNode().put("stopReason", reason);
        }
    }
}
