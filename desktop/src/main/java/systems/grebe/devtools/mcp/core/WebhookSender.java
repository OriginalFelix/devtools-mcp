package systems.grebe.devtools.mcp.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;

/**
 * Stellt Webhooks zu – mit dem SSRF-Schutz, den die Events-Extension verlangt: nur {@code https}, der Name wird hier
 * aufgelöst und <em>jede</em> Adresse muss öffentlich sein, verbunden wird mit genau der geprüften Adresse (Host-Header,
 * SNI und Zertifikatsprüfung mit dem ursprünglichen Namen), Weiterleitungen werden nicht verfolgt.
 */
public class WebhookSender {

    /** Antwort; {@code body} höchstens {@link #MAX_BODY} Bytes. */
    public record Response(int status, String body) {
    }

    /** Zustellung gescheitert; {@code reason} ist eine der Kategorien der Extension. */
    public static final class DeliveryException extends IOException {
        private final String reason;

        public DeliveryException(String reason, String message) {
            super(message);
            this.reason = reason;
        }

        public String reason() {
            return reason;
        }
    }

    static final int TIMEOUT_MS = 5_000;
    static final int MAX_BODY = 64 * 1024;

    public Response post(URI url, Map<String, String> headers, byte[] body) throws IOException {
        String host = checkUrl(url);
        int port = url.getPort() < 0 ? 443 : url.getPort();
        InetAddress address = resolve(host);
        try (Socket raw = new Socket()) {
            raw.connect(new InetSocketAddress(address, port), TIMEOUT_MS);
            raw.setSoTimeout(TIMEOUT_MS);
            try (SSLSocket tls = (SSLSocket) SSLContext.getDefault().getSocketFactory()
                    .createSocket(raw, host, port, true)) {
                SSLParameters p = tls.getSSLParameters();
                p.setEndpointIdentificationAlgorithm("HTTPS");
                if (!isIpLiteral(host)) {
                    p.setServerNames(List.of(new SNIHostName(host)));
                }
                tls.setSSLParameters(p);
                tls.startHandshake();
                write(tls.getOutputStream(), url, host, port, headers, body);
                return read(tls.getInputStream());
            }
        } catch (ConnectException e) {
            throw new DeliveryException("connection_refused", e.getMessage());
        } catch (SocketTimeoutException e) {
            throw new DeliveryException("timeout", "keine Antwort in " + TIMEOUT_MS + " ms");
        } catch (SSLException e) {
            throw new DeliveryException("tls_error", e.getMessage());
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Prüft Form und Schema; liefert den Hostnamen. */
    static String checkUrl(URI url) {
        if (url == null || !"https".equalsIgnoreCase(url.getScheme()) || url.getHost() == null
                || url.getRawUserInfo() != null || url.getRawFragment() != null) {
            throw new IllegalArgumentException("Webhook-URL muss eine https-URL ohne Benutzerangaben und Fragment sein: "
                    + url);
        }
        return url.getHost().startsWith("[") ? url.getHost().substring(1, url.getHost().length() - 1) : url.getHost();
    }

    /** Erste Adresse von {@code host}, wenn <em>alle</em> öffentlich sind (zum Zeitpunkt der Zustellung). */
    InetAddress resolve(String host) throws IOException {
        InetAddress[] all;
        try {
            all = InetAddress.getAllByName(host);
        } catch (IOException e) {
            throw new DeliveryException("connection_refused", "Name nicht auflösbar: " + host);
        }
        for (InetAddress a : all) {
            if (!isPublic(a)) {
                throw new DeliveryException("connection_refused", "Adresse " + a.getHostAddress()
                        + " ist nicht öffentlich – Webhooks gehen nur an öffentliche Adressen.");
            }
        }
        return all[0];
    }

    /** Öffentlich routbar – nicht lokal, privat, Link-Local, Multicast oder für Doku/Tests reserviert. */
    static boolean isPublic(InetAddress a) {
        if (a.isAnyLocalAddress() || a.isLoopbackAddress() || a.isLinkLocalAddress() || a.isSiteLocalAddress()
                || a.isMulticastAddress()) {
            return false;
        }
        byte[] b = a.getAddress();
        if (a instanceof Inet4Address) {
            int x = b[0] & 0xff;
            int y = b[1] & 0xff;
            int z = b[2] & 0xff;
            return !(x == 0 || x >= 240                                  // "this network", reserviert, Broadcast
                    || x == 100 && (y & 0xc0) == 64                       // 100.64.0.0/10 CGNAT
                    || x == 192 && y == 0 && (z == 0 || z == 2)          // 192.0.0.0/24, 192.0.2.0/24
                    || x == 198 && (y == 18 || y == 19)                  // 198.18.0.0/15 Benchmark
                    || x == 198 && y == 51 && z == 100                   // 198.51.100.0/24
                    || x == 203 && y == 0 && z == 113);                  // 203.0.113.0/24
        }
        if (a instanceof Inet6Address) {
            int first = b[0] & 0xff;
            if ((first & 0xfe) == 0xfc) {                                // fc00::/7 Unique Local
                return false;
            }
            if (first == 0x20 && b[1] == 0x01 && (b[2] & 0xff) == 0x0d && (b[3] & 0xff) == 0xb8) {
                return false;                                            // 2001:db8::/32 Doku
            }
            if (first == 0x20 && b[1] == 0x01 && (b[2] & 0xfe) == 0) {
                return false;                                            // 2001::/23 IETF-Sonderzwecke
            }
            boolean zeroPrefix = true;
            for (int i = 0; i < 10; i++) {
                zeroPrefix &= b[i] == 0;
            }
            if (zeroPrefix) {                                            // ::/80 – u.a. IPv4-mapped, -compatible
                return false;
            }
            return !(first == 0x00 && b[1] == 0x64 && (b[2] & 0xff) == 0xff && (b[3] & 0xff) == 0x9b); // 64:ff9b::/96
        }
        return false;
    }

    private static boolean isIpLiteral(String host) {
        return host.contains(":") || host.chars().allMatch(c -> c == '.' || Character.isDigit(c));
    }

    private static void write(OutputStream out, URI url, String host, int port, Map<String, String> headers,
                              byte[] body) throws IOException {
        String path = url.getRawPath() == null || url.getRawPath().isEmpty() ? "/" : url.getRawPath();
        if (url.getRawQuery() != null) {
            path += "?" + url.getRawQuery();
        }
        String hostHeader = (host.contains(":") ? "[" + host + "]" : host) + (port == 443 ? "" : ":" + port);
        StringBuilder head = new StringBuilder("POST ").append(path).append(" HTTP/1.1\r\n")
                .append("Host: ").append(hostHeader).append("\r\n")
                .append("Content-Type: application/json\r\n")
                .append("Content-Length: ").append(body.length).append("\r\n")
                .append("User-Agent: devtools-mcp\r\n")
                .append("Connection: close\r\n");
        headers.forEach((k, v) -> {
            if (k.matches("[A-Za-z0-9-]+") && !v.contains("\r") && !v.contains("\n")) {
                head.append(k).append(": ").append(v).append("\r\n");
            }
        });
        head.append("\r\n");
        out.write(head.toString().getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    /** Liest Statuszeile, Kopf und den (ggf. chunked) Body; Weiterleitungen werden als Status zurückgegeben. */
    static Response read(InputStream in) throws IOException {
        String status = line(in);
        String[] parts = status.split(" ", 3);
        if (parts.length < 2 || !parts[0].startsWith("HTTP/")) {
            throw new DeliveryException("http_5xx", "keine HTTP-Antwort");
        }
        int code;
        try {
            code = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            throw new DeliveryException("http_5xx", "ungültige Statuszeile");
        }
        boolean chunked = false;
        long length = -1;
        for (String h = line(in); !h.isEmpty(); h = line(in)) {
            String lower = h.toLowerCase(Locale.ROOT);
            if (lower.startsWith("transfer-encoding:") && lower.contains("chunked")) {
                chunked = true;
            } else if (lower.startsWith("content-length:")) {
                length = Long.parseLong(h.substring(15).trim());
            }
        }
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        if (chunked) {
            for (int size = Integer.parseInt(line(in).split(";")[0].trim(), 16); size > 0 && body.size() < MAX_BODY;
                 size = Integer.parseInt(line(in).split(";")[0].trim(), 16)) {
                body.write(in.readNBytes(size));
                line(in);
            }
        } else {
            body.write(in.readNBytes((int) Math.min(length < 0 ? MAX_BODY : length, MAX_BODY)));
        }
        return new Response(code, body.toString(StandardCharsets.UTF_8));
    }

    private static String line(InputStream in) throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int c = in.read(); c != '\n'; c = in.read()) {
            if (c < 0) {
                break;
            }
            if (c != '\r') {
                sb.append((char) c);
            }
            if (sb.length() > 8192) {
                throw new DeliveryException("http_5xx", "Kopfzeile zu lang");
            }
        }
        return sb.toString();
    }
}
