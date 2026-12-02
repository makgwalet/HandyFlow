package za.co.handyflow.platform.documents.application.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.documents.application.DocumentScanner;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/**
 * Scans through a ClamAV daemon (clamd) using its INSTREAM command. Switched on with {@code documents.scan.provider=clamav};
 * the host and port are {@code documents.scan.clamav.host} (default localhost) and {@code .port} (default 3310).
 * Any connection problem returns ERROR, never CLEAN, so with {@code documents.scan.required=true} the file is refused.
 */
@Component
@ConditionalOnProperty(name = "documents.scan.provider", havingValue = "clamav")
public class ClamAvDocumentScanner implements DocumentScanner {

    private static final Logger log = LoggerFactory.getLogger(ClamAvDocumentScanner.class);
    private static final int CHUNK = 8192;

    private final String host;
    private final int port;
    private final int timeoutMillis;

    public ClamAvDocumentScanner(@Value("${documents.scan.clamav.host:localhost}") String host,
                                 @Value("${documents.scan.clamav.port:3310}") int port,
                                 @Value("${documents.scan.clamav.timeout-millis:15000}") int timeoutMillis) {
        this.host = host;
        this.port = port;
        this.timeoutMillis = timeoutMillis;
    }

    @Override
    public Result scan(String fileName, String contentType, byte[] content) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMillis);
            socket.setSoTimeout(timeoutMillis);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            out.write("zINSTREAM\0".getBytes(StandardCharsets.US_ASCII));
            for (int offset = 0; offset < content.length; offset += CHUNK) {
                int len = Math.min(CHUNK, content.length - offset);
                out.writeInt(len);
                out.write(content, offset, len);
            }
            out.writeInt(0);
            out.flush();
            return interpret(readAll(socket.getInputStream()));
        } catch (IOException e) {
            log.warn("ClamAV scan failed for {}: {}", fileName, e.toString());
            return new Result(Status.ERROR, "scanner unreachable");
        }
    }

    /** clamd answers "stream: OK", "stream: Eicar-Test-Signature FOUND" or "... ERROR". */
    static Result interpret(String reply) {
        String r = reply == null ? "" : reply.replace("\0", "").trim();
        if (r.endsWith("OK")) return Result.clean();
        if (r.endsWith("FOUND")) {
            String name = r.startsWith("stream:") ? r.substring("stream:".length()).trim() : r;
            return new Result(Status.INFECTED, name.substring(0, name.length() - "FOUND".length()).trim());
        }
        return new Result(Status.ERROR, r.isEmpty() ? "empty reply from scanner" : r);
    }

    private static String readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] b = new byte[512];
        int n;
        while ((n = in.read(b)) > 0) buf.write(b, 0, n);
        return buf.toString(StandardCharsets.US_ASCII);
    }
}
