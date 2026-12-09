package systems.grebe.devtools.mcp.server;

import java.io.ByteArrayInputStream;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import io.modelcontextprotocol.common.McpTransportContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.ai.mcp.customizer.McpServerCustomizer;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStreamableServerTransportProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import systems.grebe.devtools.mcp.core.EventService;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reicht die JSON-RPC-ID eines {@code events/stream}-Requests an dessen Handler durch: Das SDK übergibt Handlern nur
 * Exchange und Parameter, die Events-Extension nennt das Abo aber nach der Request-ID. Der Filter liest sie aus dem
 * Body (und gibt ihn unverändert weiter), der Kontext-Extractor legt sie in den {@link McpTransportContext}
 * ({@code exchange.transportContext().get(}{@link EventService#REQUEST_ID}{@code )}).
 */
@Component
public class JsonRpcIdFilter extends OncePerRequestFilter {

    private static final String ATTRIBUTE = JsonRpcIdFilter.class.getName() + ".id";
    private static final byte[] MARKER = "events/stream".getBytes(StandardCharsets.UTF_8);
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod())
                || !request.getRequestURI().equals(request.getContextPath() + "/mcp");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        byte[] body = request.getInputStream().readAllBytes();
        if (contains(body, MARKER)) {
            Object id = streamRequestId(body);
            if (id != null) {
                request.setAttribute(ATTRIBUTE, id);
            }
        }
        chain.doFilter(new CachedBody(request, body), response);
    }

    /** ID, wenn {@code body} ein einzelner {@code events/stream}-Request ist. */
    static Object streamRequestId(byte[] body) {
        try {
            JsonNode n = JSON.readTree(body);
            if (n != null && n.isObject() && "events/stream".equals(n.path("method").asString(""))) {
                JsonNode id = n.get("id");
                return id == null || id.isNull() ? null : id.isNumber() ? id.numberValue() : id.asString();
            }
        } catch (RuntimeException e) {
            // kein gültiges JSON – das SDK antwortet mit dem passenden Fehler
        }
        return null;
    }

    @Bean
    static McpServerCustomizer<WebMvcStreamableServerTransportProvider.Builder> jsonRpcIdContext() {
        return builder -> builder.contextExtractor(request -> request.attribute(ATTRIBUTE)
                .map(id -> McpTransportContext.create(Map.of(EventService.REQUEST_ID, id)))
                .orElse(McpTransportContext.EMPTY));
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    /** Request, dessen Body schon gelesen wurde und hier erneut geliefert wird. */
    private static final class CachedBody extends HttpServletRequestWrapper {
        private final byte[] body;

        CachedBody(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream in = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return in.read();
                }

                @Override
                public int read(byte[] b, int off, int len) {
                    return in.read(b, off, len);
                }

                @Override
                public boolean isFinished() {
                    return in.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException();
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            return new BufferedReader(new InputStreamReader(getInputStream(), StandardCharsets.UTF_8));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }
}
