package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PinnedPostTest {
    @Test void theRequestHasTheFramingHeadersItOwns() throws Exception {
        Map<String, String> h = new LinkedHashMap<>();
        h.put("Content-Type", "application/json");
        h.put("Host", "evil.example"); h.put("Content-Length", "1"); h.put("Connection", "keep-alive");
        h.put("X-Note", "a\r\nInjected: yes");
        String r = new String(PinnedPost.request(URI.create("https://hooks.example.com/in/1?x=2"), h, "{\"a\":1}"), StandardCharsets.UTF_8);
        assertThat(r.startsWith("POST /in/1?x=2 HTTP/1.1\r\nHost: hooks.example.com\r\n")).isTrue();
        assertThat(r.contains("Host: evil.example")).isFalse();
        assertThat(r.contains("Content-Length: 7\r\nConnection: close\r\n\r\n{\"a\":1}")).isTrue();
        assertThat(r.contains("\r\nInjected: yes")).isFalse();
        assertThat(r.contains("X-Note: a  Injected: yes")).isTrue();
    }

    @Test void aPathlessAddressPostsToSlashAndAKeepsAnOddPort() {
        String r = new String(PinnedPost.request(URI.create("https://hooks.example.com:8443"), Map.of(), ""), StandardCharsets.UTF_8);
        assertThat(r.startsWith("POST / HTTP/1.1\r\nHost: hooks.example.com:8443\r\n")).isTrue();
    }

    @Test void readsTheStatusCodeAndRefusesAnythingElse() throws Exception {
        assertThat(PinnedPost.statusCode("HTTP/1.1 204 No Content")).isEqualTo(204);
        assertThat(PinnedPost.statusCode("HTTP/1.0 503")).isEqualTo(503);
        for (String bad : new String[]{null, "", "SSH-2.0-OpenSSH", "HTTP/1.1", "HTTP/1.1 abc", "HTTP/1.1 99", "HTTP/1.1 600"}) {
            boolean refused = false;
            try { PinnedPost.statusCode(bad); } catch (java.io.IOException e) { refused = true; }
            assertThat(refused).as(String.valueOf(bad)).isTrue();
        }
    }

    @Test void callsTheCheckedAddressWhateverTheNameSaysAndSendsTheBody() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            ByteArrayOutputStream got = new ByteArrayOutputStream();
            Thread t = new Thread(() -> {
                try (Socket c = server.accept()) {
                    InputStream in = c.getInputStream();
                    byte[] buf = new byte[4096]; int n;
                    // read until the body (7 bytes after the blank line) has arrived
                    while ((n = in.read(buf)) > 0) { got.write(buf, 0, n); if (new String(got.toByteArray(), StandardCharsets.UTF_8).endsWith("{\"a\":1}")) break; }
                    c.getOutputStream().write("HTTP/1.1 202 Accepted\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                } catch (Exception ignored) { }
            });
            t.start();
            // the name in the address does not resolve anywhere: only the pinned address is used
            URI uri = URI.create("https://name-that-does-not-exist.invalid:" + server.getLocalPort() + "/hook");
            int code = PinnedPost.post(uri, InetAddress.getLoopbackAddress(), Map.of("X-HandyFlow-Event", "CUSTOMER_CREATED"), "{\"a\":1}", Duration.ofSeconds(5), (plain, host, port) -> plain);
            t.join(2000);
            assertThat(code).isEqualTo(202);
            String seen = got.toString(StandardCharsets.UTF_8);
            assertThat(seen.startsWith("POST /hook HTTP/1.1\r\n")).isTrue();
            assertThat(seen.contains("X-HandyFlow-Event: CUSTOMER_CREATED\r\n")).isTrue();
        }
    }

    @Test void theSenderUsesTheOneLookupItCheckedAndTheNameIsOnlyForTheCertificate() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/WebhookSender.java"));
        assertThat(s.contains("InetAddress[] found = InetAddress.getAllByName(uri.getHost());")).isTrue();
        assertThat(s.contains("PinnedPost.post(uri, found[0], headers, body, TIMEOUT, PinnedPost.TLS)")).isTrue();
        assertThat(s.split("getAllByName", -1).length - 1).isEqualTo(1); // exactly one lookup
        assertThat(s.contains("InterruptedException")).isFalse(); // nothing in the call throws it, and javac refuses a catch for it
        assertThat(s.contains("HttpClient")).isFalse(); // no second lookup behind our back
        String p = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/PinnedPost.java"));
        assertThat(p.contains("setEndpointIdentificationAlgorithm(\"HTTPS\")")).isTrue();
    }
}
