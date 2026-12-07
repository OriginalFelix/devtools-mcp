package systems.grebe.devtools.mcp.cockpit;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * JSON-RPC-2.0-Verbindung des <a href="https://agentclientprotocol.com">Agent Client Protocol</a> (eine Nachricht je
 * Zeile). Beide Seiten sind gleich gebaut: das Cockpit als Client zu einem Agenten-Prozess ({@link #start}) und der
 * eingebaute {@link ClaudeCodeAgent} als Agent ({@link #connect}). Anbieterneutral – welcher Agent läuft, bestimmt
 * allein der Befehl.
 */
public final class AcpConnection implements AutoCloseable {

    private static final Logger LOG = LoggerFactory.getLogger(AcpConnection.class);
    static final JsonMapper JSON = JsonMapper.builder().build();

    /** Nachrichten des Agenten an den Client. */
    public interface Handler {
        void notification(String method, JsonNode params);

        /** Antwort auf eine Anfrage; {@code null} im Future = leeres Ergebnis. Unbekannte Methoden: {@link AcpError}. */
        CompletableFuture<JsonNode> request(String method, JsonNode params);
    }

    /** JSON-RPC-Fehler. */
    public static final class AcpError extends RuntimeException {
        final int code;

        public AcpError(int code, String message) {
            super(message);
            this.code = code;
        }
    }

    private final Process process;
    private final OutputStream out;
    private final Handler handler;
    private final AtomicLong ids = new AtomicLong();
    private final Map<Long, CompletableFuture<JsonNode>> pending = new ConcurrentHashMap<>();
    /** Endet, wenn die Gegenseite die Verbindung schließt. */
    final CompletableFuture<Void> closed = new CompletableFuture<>();
    private volatile boolean shut;

    public static AcpConnection start(List<String> command, Path cwd, Handler handler) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(command);
        if (cwd != null) {
            pb.directory(cwd.toFile());
        }
        Process p = pb.start();
        AcpConnection client = new AcpConnection(p, p.getOutputStream(), handler);
        Thread.ofVirtual().name("acp-in").start(() -> client.readLoop(client.process.getInputStream()));
        Thread.ofVirtual().name("acp-err").start(() -> client.drainStderr(client.process.getErrorStream()));
        client.process.onExit().thenRun(() -> client.failPending("Agent beendet (Exit " + client.process.exitValue() + ")"));
        return client;
    }

    /** Über fertige Streams statt eines Prozesses, z.B. zum eingebauten Agenten im selben Prozess. */
    static AcpConnection connect(InputStream in, OutputStream out, Handler handler) {
        AcpConnection client = new AcpConnection(null, out, handler);
        Thread.ofVirtual().name("acp-in").start(() -> client.readLoop(in));
        return client;
    }

    private AcpConnection(Process process, OutputStream out, Handler handler) {
        this.process = process;
        this.out = out;
        this.handler = handler;
    }

    public CompletableFuture<JsonNode> call(String method, Object params) {
        long id = ids.incrementAndGet();
        CompletableFuture<JsonNode> f = new CompletableFuture<>();
        pending.put(id, f);
        ObjectNode msg = JSON.createObjectNode().put("jsonrpc", "2.0").put("id", id).put("method", method);
        msg.set("params", JSON.valueToTree(params));
        try {
            send(msg);
        } catch (IOException e) {
            pending.remove(id);
            f.completeExceptionally(e);
        }
        return f;
    }

    public void notify(String method, Object params) {
        ObjectNode msg = JSON.createObjectNode().put("jsonrpc", "2.0").put("method", method);
        msg.set("params", JSON.valueToTree(params));
        try {
            send(msg);
        } catch (IOException e) {
            LOG.debug("ACP-Benachrichtigung {} nicht gesendet: {}", method, e.getMessage());
        }
    }

    public boolean alive() {
        return !shut && (process == null ? !closed.isDone() : process.isAlive());
    }

    private synchronized void send(JsonNode msg) throws IOException {
        out.write((JSON.writeValueAsString(msg) + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private void readLoop(InputStream in) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = r.readLine()) != null) {
                if (!line.isBlank()) {
                    dispatch(line);
                }
            }
        } catch (IOException e) {
            LOG.debug("ACP-Verbindung gelesen bis: {}", e.getMessage());
        }
        failPending("Verbindung zum Agenten beendet");
        closed.complete(null);
    }

    private void dispatch(String line) {
        JsonNode msg;
        try {
            msg = JSON.readTree(line);
        } catch (RuntimeException e) {
            LOG.warn("Keine JSON-RPC-Nachricht vom Agenten: {}", line);
            return;
        }
        JsonNode id = msg.get("id");
        String method = msg.path("method").asString(null);
        if (method == null && id != null) { // Antwort auf unsere Anfrage
            CompletableFuture<JsonNode> f = pending.remove(id.asLong());
            if (f != null) {
                JsonNode err = msg.get("error");
                if (err != null) {
                    f.completeExceptionally(new AcpError(err.path("code").asInt(), err.path("message").asString("")));
                } else {
                    f.complete(msg.path("result"));
                }
            }
        } else if (method != null && id == null) {
            handler.notification(method, msg.path("params"));
        } else if (method != null) {
            CompletableFuture<JsonNode> answer;
            try {
                answer = handler.request(method, msg.path("params"));
            } catch (RuntimeException e) {
                answer = CompletableFuture.failedFuture(e);
            }
            answer.whenComplete((result, error) -> respond(id, result, error));
        }
    }

    private void respond(JsonNode id, JsonNode result, Throwable error) {
        ObjectNode msg = JSON.createObjectNode().put("jsonrpc", "2.0");
        msg.set("id", id);
        if (error != null) {
            Throwable cause = error.getCause() != null && !(error instanceof AcpError) ? error.getCause() : error;
            int code = cause instanceof AcpError a ? a.code : -32603;
            msg.putObject("error").put("code", code).put("message", String.valueOf(cause.getMessage()));
        } else {
            msg.set("result", result == null ? JSON.nullNode() : result);
        }
        try {
            send(msg);
        } catch (IOException e) {
            LOG.debug("ACP-Antwort nicht gesendet: {}", e.getMessage());
        }
    }

    private void drainStderr(InputStream err) {
        try (BufferedReader r = new BufferedReader(new InputStreamReader(err, StandardCharsets.UTF_8))) {
            r.lines().forEach(l -> LOG.debug("[agent] {}", l));
        } catch (IOException ignored) {
            // Prozess beendet
        }
    }

    private void failPending(String reason) {
        pending.values().forEach(f -> f.completeExceptionally(new IOException(reason)));
        pending.clear();
    }

    @Override
    public void close() {
        shut = true;
        if (process != null) {
            process.descendants().forEach(ProcessHandle::destroy);
            process.destroy();
        } else {
            try {
                out.close(); // Gegenseite im selben Prozess sieht das Ende ihres Eingangs
            } catch (IOException ignored) {
                // schon zu
            }
        }
        failPending("Verbindung geschlossen");
    }
}
