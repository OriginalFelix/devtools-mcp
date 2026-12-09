package systems.grebe.devtools.mcp.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.ByteArrayInputStream;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

class WebhookSenderTest {

    static boolean pub(String ip) throws Exception {
        return WebhookSender.isPublic(InetAddress.getByName(ip));
    }

    @Test
    void onlyPublicAddressesAreAllowed() throws Exception {
        assertThat(pub("8.8.8.8")).isTrue();
        assertThat(pub("2606:4700:4700::1111")).isTrue();
        for (String ip : new String[]{"127.0.0.1", "10.1.2.3", "172.16.0.1", "192.168.1.1", "169.254.169.254",
                "100.64.0.1", "0.0.0.0", "224.0.0.1", "255.255.255.255", "192.0.2.1", "198.18.0.1", "::1", "fe80::1",
                "fd00::1", "::ffff:127.0.0.1", "2001:db8::1", "64:ff9b::a00:1"}) {
            assertThat(pub(ip)).as(ip).isFalse();
        }
    }

    @Test
    void resolveRejectsNamesPointingInward() {
        assertThatThrownBy(() -> new WebhookSender().resolve("localhost"))
                .isInstanceOf(WebhookSender.DeliveryException.class).hasMessageContaining("nicht öffentlich");
    }

    @Test
    void onlyPlainHttpsUrls() {
        assertThat(WebhookSender.checkUrl(URI.create("https://hooks.example.com/a?b=c"))).isEqualTo("hooks.example.com");
        for (String url : new String[]{"http://hooks.example.com/", "https://user@hooks.example.com/",
                "https://hooks.example.com/#x", "ftp://hooks.example.com/"}) {
            assertThatThrownBy(() -> WebhookSender.checkUrl(URI.create(url))).as(url)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void readsPlainAndChunkedResponses() throws Exception {
        WebhookSender.Response plain = WebhookSender.read(new ByteArrayInputStream(
                "HTTP/1.1 200 OK\r\nContent-Length: 2\r\n\r\nok".getBytes(StandardCharsets.UTF_8)));
        assertThat(plain).isEqualTo(new WebhookSender.Response(200, "ok"));
        WebhookSender.Response chunked = WebhookSender.read(new ByteArrayInputStream(
                "HTTP/1.1 202 Accepted\r\nTransfer-Encoding: chunked\r\n\r\n3\r\nabc\r\n2\r\nde\r\n0\r\n\r\n"
                        .getBytes(StandardCharsets.UTF_8)));
        assertThat(chunked).isEqualTo(new WebhookSender.Response(202, "abcde"));
        assertThat(WebhookSender.read(new ByteArrayInputStream("HTTP/1.1 302 Found\r\nLocation: https://x/\r\n"
                .getBytes(StandardCharsets.UTF_8))).status()).isEqualTo(302);
    }
}
