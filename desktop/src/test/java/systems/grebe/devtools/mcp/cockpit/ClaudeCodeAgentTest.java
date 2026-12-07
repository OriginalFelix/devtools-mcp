package systems.grebe.devtools.mcp.cockpit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.channels.Channels;
import java.nio.channels.Pipe;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/** Eingebauter Claude-Code-Agent gegen eine nachgebaute claude-CLI, die stream-json spricht. */
class ClaudeCodeAgentTest {

    @Test
    void translatesStreamJsonAndPermissions() throws Exception {
        List<JsonNode> toCli = new CopyOnWriteArrayList<>();
        AtomicReference<List<String>> started = new AtomicReference<>();
        ClaudeCodeAgent.Launcher launcher = (cmd, cwd) -> {
            started.set(cmd);
            return fakeCli(toCli);
        };
        List<AgentSession.PermissionRequest> asked = new CopyOnWriteArrayList<>();
        AgentSession session = new AgentSession(new AgentSession.Agent("Claude", List.of("claude"), true), Path.of("."),
                new AgentSession.Options("sonnet", "high"), Clock.systemUTC(), req -> {
                    asked.add(req);
                    return CompletableFuture.completedFuture("always");
                }, () -> { });
        session.connect(ClaudeCodeAgent.inProcess(List.of("claude"), launcher, session.handler()),
                new AgentSession.DevtoolsMcp("http://127.0.0.1:8765/mcp", "tok", "java", null));

        StageRun run = session.prompt("Teste das").get(5, TimeUnit.SECONDS);

        assertThat(started.get()).containsSubsequence("claude", "--model", "sonnet", "--effort", "high", "-p", "--input-format", "stream-json",
                "--permission-prompt-tool", "stdio", "--mcp-config");
        assertThat(started.get().getLast()).contains("\"devtools\"", "Bearer tok");
        assertThat(run.state()).isEqualTo(StageRun.State.DONE);
        assertThat(run.cells(Instant.now())).containsOnlyKeys("execute", "read");
        assertThat(run.cells(Instant.now()).get("read").state()).isEqualTo(StageRun.State.FAILED);
        assertThat(asked).extracting(AgentSession.PermissionRequest::title).containsExactly("Bash ./gradlew test");
        assertThat(session.transcript()).extracting(AgentSession.Entry::text)
                .contains("Teste das", "Alles grün", "Bash ./gradlew test", "Read /nicht/da",
                        "Read /nicht/da – fehlgeschlagen: fehlt");
        JsonNode permission = toCli.stream().filter(m -> "control_response".equals(m.path("type").asString())
                && "perm-1".equals(m.path("response").path("request_id").asString())).findFirst().orElseThrow();
        JsonNode answer = permission.path("response").path("response");
        assertThat(answer.path("behavior").asString()).isEqualTo("allow");
        // nur die Regel, nicht der Moduswechsel – und nur für diese Session statt dauerhaft im Projekt
        assertThat(answer.path("updatedPermissions")).hasSize(1);
        assertThat(answer.path("updatedPermissions").get(0).path("destination").asString()).isEqualTo("session");
        assertThat(asked.getFirst().options()).extracting(AgentSession.PermissionOption::kind)
                .containsExactly("allow_once", "allow_always", "allow_always", "reject_once");
        assertThat(asked.getFirst().options().get(2).name())
                .isEqualTo("Dauerhaft erlauben: Bash(./gradlew test *) (Projekt, .claude/settings.local.json)");
        assertThat(asked.getFirst().options().get(1).name())
                .isEqualTo("Immer erlauben: Bash(./gradlew test *) (diese Session)");
        assertThat(session.alive()).isTrue();

        session.prompt("Noch was"); // die nachgebaute CLI antwortet darauf nicht mehr: Lauf bleibt offen
        session.close();

        assertThat(session.alive()).isFalse();
        assertThat(session.runs().getLast().state()).isEqualTo(StageRun.State.CANCELLED);
        assertThat(session.transcript().getLast().text()).isEqualTo("Session beendet");
    }

    @Test
    void alwaysAllowWithoutSuggestionCoversWholeTool() {
        List<JsonNode> rules = ClaudeCodeAgent.rules("mcp__devtools__ticket_get",
                AcpConnection.JSON.createArrayNode(), "session");
        assertThat(ClaudeCodeAgent.ruleLabel(rules)).isEqualTo("mcp__devtools__ticket_get");
        assertThat(rules.getFirst().path("destination").asString()).isEqualTo("session");
    }

    @Test
    void kindsAndTitles() {
        assertThat(ClaudeCodeAgent.kind("Grep")).isEqualTo("search");
        assertThat(ClaudeCodeAgent.kind("mcp__devtools__git_status")).isEqualTo("other");
        assertThat(ClaudeCodeAgent.title("Read", AcpConnection.JSON.readTree("{\"file_path\":\"/a/B.java\"}")))
                .isEqualTo("Read /a/B.java");
        assertThat(ClaudeCodeAgent.title("TodoWrite", AcpConnection.JSON.createObjectNode())).isEqualTo("TodoWrite");
    }

    /** Antwortet auf eine Nutzernachricht mit Text, zwei Werkzeugen (eins mit Freigabe, eins scheitert) und result. */
    private static ClaudeCodeAgent.Cli fakeCli(List<JsonNode> received) throws IOException {
        Pipe in = Pipe.open();
        Pipe out = Pipe.open();
        OutputStream cliOut = Channels.newOutputStream(out.sink());
        InputStream cliIn = Channels.newInputStream(in.source());
        Thread.ofVirtual().start(() -> {
            try (BufferedReader r = new BufferedReader(new InputStreamReader(cliIn, StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    JsonNode m = AcpConnection.JSON.readTree(line);
                    received.add(m);
                    if ("user".equals(m.path("type").asString()) && line.contains("Teste das")) {
                        emit(cliOut, "{\"type\":\"system\",\"subtype\":\"init\",\"session_id\":\"x\"}");
                        emit(cliOut, "{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"tool_use\",\"id\":\"tu1\","
                                + "\"name\":\"Bash\",\"input\":{\"command\":\"./gradlew test\"}}]}}");
                        emit(cliOut, "{\"type\":\"control_request\",\"request_id\":\"perm-1\",\"request\":{\"subtype\":"
                                + "\"can_use_tool\",\"tool_name\":\"Bash\",\"tool_use_id\":\"tu1\","
                                + "\"input\":{\"command\":\"./gradlew test\"},\"permission_suggestions\":[{\"type\":\"addRules\","
                                + "\"rules\":[{\"toolName\":\"Bash\",\"ruleContent\":\"./gradlew test *\"}],\"behavior\":\"allow\","
                                + "\"destination\":\"localSettings\"},{\"type\":\"setMode\",\"mode\":\"acceptEdits\","
                                + "\"destination\":\"session\"}]}}");
                    } else if ("control_response".equals(m.path("type").asString())
                            && "perm-1".equals(m.path("response").path("request_id").asString())) {
                        emit(cliOut, "{\"type\":\"user\",\"message\":{\"content\":[{\"type\":\"tool_result\","
                                + "\"tool_use_id\":\"tu1\",\"content\":\"ok\"}]}}");
                        emit(cliOut, "{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"tool_use\",\"id\":\"tu2\","
                                + "\"name\":\"Read\",\"input\":{\"file_path\":\"/nicht/da\"}}]}}");
                        emit(cliOut, "{\"type\":\"user\",\"message\":{\"content\":[{\"type\":\"tool_result\","
                                + "\"tool_use_id\":\"tu2\",\"is_error\":true,\"content\":\"fehlt\"}]}}");
                        emit(cliOut, "{\"type\":\"assistant\",\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"Alles grün\"}]}}");
                        emit(cliOut, "{\"type\":\"result\",\"subtype\":\"success\",\"is_error\":false,\"result\":\"Alles grün\"}");
                    }
                }
            } catch (IOException e) {
                // beendet
            }
        });
        OutputStream stdin = Channels.newOutputStream(in.sink());
        InputStream stdout = Channels.newInputStream(out.source());
        return new ClaudeCodeAgent.Cli() {
            @Override
            public InputStream stdout() {
                return stdout;
            }

            @Override
            public OutputStream stdin() {
                return stdin;
            }

            @Override
            public void close() {
                try {
                    stdin.close();
                    cliOut.close();
                } catch (IOException ignored) {
                    // schon zu
                }
            }
        };
    }

    private static void emit(OutputStream out, String line) throws IOException {
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
