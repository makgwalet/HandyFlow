package za.co.handyflow.platform.documents.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.documents.application.DocumentScanner.Status;

import java.io.DataInputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class ClamAvDocumentScannerTest {

    @Test
    @DisplayName("clamd replies are read: OK is clean, FOUND names the signature, anything else is an error")
    void interpret_replies() {
        assertThat(ClamAvDocumentScanner.interpret("stream: OK\0").status()).isEqualTo(Status.CLEAN);
        var found = ClamAvDocumentScanner.interpret("stream: Eicar-Test-Signature FOUND\0");
        assertThat(found.status()).isEqualTo(Status.INFECTED);
        assertThat(found.detail()).isEqualTo("Eicar-Test-Signature");
        assertThat(ClamAvDocumentScanner.interpret("INSTREAM size limit exceeded. ERROR").status()).isEqualTo(Status.ERROR);
        assertThat(ClamAvDocumentScanner.interpret("").status()).isEqualTo(Status.ERROR);
        assertThat(ClamAvDocumentScanner.interpret(null).status()).isEqualTo(Status.ERROR);
    }

    @Test
    @DisplayName("an unreachable scanner is an ERROR, never CLEAN")
    void unreachable_isError() throws Exception {
        int port;
        try (ServerSocket s = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) { port = s.getLocalPort(); }
        var scanner = new ClamAvDocumentScanner("127.0.0.1", port, 500);
        assertThat(scanner.scan("a.pdf", "application/pdf", new byte[]{1}).status()).isEqualTo(Status.ERROR);
    }

    @Test
    @DisplayName("the file is sent as zINSTREAM with length-prefixed chunks and a zero terminator")
    void sends_instream_protocol() throws Exception {
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            byte[] content = new byte[10000];
            Thread fake = new Thread(() -> {
                try (var c = server.accept()) {
                    var in = new DataInputStream(c.getInputStream());
                    byte[] cmd = new byte[10];
                    in.readFully(cmd);
                    assertThat(new String(cmd, StandardCharsets.US_ASCII)).isEqualTo("zINSTREAM\0");
                    int total = 0, len;
                    while ((len = in.readInt()) > 0) { in.readFully(new byte[len]); total += len; }
                    assertThat(total).isEqualTo(10000);
                    c.getOutputStream().write("stream: OK\0".getBytes(StandardCharsets.US_ASCII));
                } catch (Exception e) { throw new RuntimeException(e); }
            });
            fake.start();
            var scanner = new ClamAvDocumentScanner("127.0.0.1", server.getLocalPort(), 5000);
            assertThat(scanner.scan("a.bin", "application/octet-stream", content).status()).isEqualTo(Status.CLEAN);
            fake.join(5000);
        }
    }
}
