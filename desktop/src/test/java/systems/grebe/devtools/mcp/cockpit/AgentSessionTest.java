package systems.grebe.devtools.mcp.cockpit;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.PipedInputStream;
import java.io.PipedOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** ACP-Session gegen einen Agenten im Test, der das Protokoll über Pipes spricht. */
class AgentSessionTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void handshakePromptToolCallsAndPermission() throws Exception {
        PipedInputStream agentIn = new PipedInputStream(1 << 16);
        PipedOutputStream clientOut = new PipedOutputStream(agentIn);
        PipedInputStream clientIn = new PipedInputStream(1 << 16);
        PipedOutputStream agentOut = new PipedOutputStream(clientIn);
        List<JsonNode> received = new java.util.concurrent.CopyOnWriteArrayList<>();
        Thread.ofVirtual().start(() -> fakeAgent(agentIn, agentOut, received));

        AgentSession session = new AgentSession(new AgentSession.Agent("Test", List.of("x"), false), Path.of("."), AgentSession.Options.DEFAULT,
                Clock.fixed(Instant.parse("2026-12-07T10:00:00Z"), ZoneOffset.UTC),
                req -> CompletableFuture.completedFuture(req.options().getFirst().id()), () -> { });
        session.connect(AcpConnection.connect(clientIn, clientOut, session.handler()),
                new AgentSession.DevtoolsMcp("http://127.0.0.1:8765/mcp", "tok", "java", null));

        StageRun run = session.prompt("Baue das Projekt").get(5, TimeUnit.SECONDS);

        assertThat(run.state()).isEqualTo(StageRun.State.DONE);
        assertThat(run.cells(Instant.now())).containsOnlyKeys("read", "execute");
        assertThat(run.cells(Instant.now()).get("execute").state()).isEqualTo(StageRun.State.FAILED);
        assertThat(session.transcript()).extracting(AgentSession.Entry::text)
                .contains("Baue das Projekt", "Hallo Welt", "gradle build");
        JsonNode newSession = received.stream().filter(m -> "session/new".equals(m.path("method").asString())).findFirst()
                .orElseThrow();
        JsonNode server = newSession.path("params").path("mcpServers").get(0);
        assertThat(server.path("type").asString()).isEqualTo("http");
        assertThat(server.path("headers").get(0).path("value").asString()).isEqualTo("Bearer tok");
        JsonNode permissionAnswer = received.stream().filter(m -> m.path("id").asString().equals("p1")).findFirst()
                .orElseThrow();
        assertThat(permissionAnswer.path("result").path("outcome").path("optionId").asString()).isEqualTo("allow");
    }

    @Test
    void stageCellsAndAverages() {
        Instant t0 = Instant.parse("2026-12-07T10:00:00Z");
        StageRun a = new StageRun(1, t0, "a");
        a.tool("1", "edit", "in_progress", t0);
        a.tool("1", null, "completed", t0.plusSeconds(4));
        a.tool("2", "unbekannt", "pending", t0);
        a.finish("cancelled", t0.plusSeconds(10));
        StageRun b = new StageRun(2, t0, "b");
        b.tool("1", "edit", "pending", t0);
        b.tool("1", "edit", "completed", t0.plusSeconds(2));
        b.finish("end_turn", t0.plusSeconds(3));

        assertThat(a.state()).isEqualTo(StageRun.State.CANCELLED);
        assertThat(a.cells(t0).get("other").duration()).isEqualTo(Duration.ofSeconds(10)); // offen bis Laufende
        assertThat(StageRun.averages(List.of(a, b), t0).get("edit")).isEqualTo(Duration.ofSeconds(3));
        assertThat(CockpitModule.command("npx", " -y  pkg ")).endsWith("npx", "-y", "pkg");
    }

    /** Antwortet auf initialize, session/new und session/prompt; während des Prompts Updates und eine Freigabe. */
    private static void fakeAgent(PipedInputStream in, OutputStream out, List<JsonNode> received) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            JsonNode prompt = null;
            while ((line = r.readLine()) != null) {
                JsonNode m = JSON.readTree(line);
                received.add(m);
                String method = m.path("method").asString("");
                switch (method) {
                    case "initialize" -> reply(out, m, "{\"protocolVersion\":1,\"agentCapabilities\":"
                            + "{\"mcpCapabilities\":{\"http\":true}},\"authMethods\":[]}");
                    case "session/new" -> reply(out, m, "{\"sessionId\":\"s1\"}");
                    case "session/prompt" -> {
                        prompt = m;
                        update(out, "{\"sessionUpdate\":\"agent_message_chunk\",\"content\":{\"type\":\"text\",\"text\":\"Hallo \"}}");
                        update(out, "{\"sessionUpdate\":\"agent_message_chunk\",\"content\":{\"type\":\"text\",\"text\":\"Welt\"}}");
                        update(out, "{\"sessionUpdate\":\"tool_call\",\"toolCallId\":\"t1\",\"title\":\"README lesen\",\"kind\":\"read\",\"status\":\"pending\"}");
                        update(out, "{\"sessionUpdate\":\"tool_call_update\",\"toolCallId\":\"t1\",\"status\":\"completed\"}");
                        update(out, "{\"sessionUpdate\":\"tool_call\",\"toolCallId\":\"t2\",\"title\":\"gradle build\",\"kind\":\"execute\",\"status\":\"pending\"}");
                        write(out, "{\"jsonrpc\":\"2.0\",\"id\":\"p1\",\"method\":\"session/request_permission\",\"params\":"
                                + "{\"sessionId\":\"s1\",\"toolCall\":{\"toolCallId\":\"t2\",\"title\":\"gradle build\"},"
                                + "\"options\":[{\"optionId\":\"allow\",\"name\":\"Erlauben\",\"kind\":\"allow_once\"}]}}");
                    }
                    default -> {
                        if (m.path("id").asString("").equals("p1") && prompt != null) { // Freigabe erhalten
                            update(out, "{\"sessionUpdate\":\"tool_call_update\",\"toolCallId\":\"t2\",\"status\":\"failed\"}");
                            reply(out, prompt, "{\"stopReason\":\"end_turn\"}");
                        }
                    }
                }
            }
        } catch (IOException e) {
            // Test beendet
        }
    }

    private static void update(OutputStream out, String update) throws IOException {
        write(out, "{\"jsonrpc\":\"2.0\",\"method\":\"session/update\",\"params\":{\"sessionId\":\"s1\",\"update\":"
                + update + "}}");
    }

    private static void reply(OutputStream out, JsonNode request, String result) throws IOException {
        write(out, "{\"jsonrpc\":\"2.0\",\"id\":" + request.get("id") + ",\"result\":" + result + "}");
    }

    private static void write(OutputStream out, String line) throws IOException {
        out.write((line + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }
}
