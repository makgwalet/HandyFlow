package za.co.handyflow.platform.crm.application.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * One HTTPS POST to an address that has already been looked up and checked.
 *
 * The normal Java client looks the name up again when it connects, so a receiver could answer the first lookup with a public
 * address and the second with an internal one. This connects to the checked address itself and uses the web address's name only
 * for the certificate check and the Host header, so there is one lookup and it is the one that was checked. Redirects are never
 * followed, only the status line of the answer is read, and the connection is closed afterwards.
 */
final class PinnedPost {
    /** Wraps the plain connection, for the certificate check. Tests pass a version that leaves it plain. */
    interface Wrap { Socket wrap(Socket plain, String host, int port) throws IOException; }

    static final Wrap TLS = (plain, host, port) -> {
        SSLSocket s = (SSLSocket) ((SSLSocketFactory) SSLSocketFactory.getDefault()).createSocket(plain, host, port, true);
        SSLParameters p = s.getSSLParameters();
        p.setEndpointIdentificationAlgorithm("HTTPS"); // the certificate must be for this name
        p.setServerNames(java.util.List.of(new SNIHostName(host)));
        s.setSSLParameters(p);
        s.startHandshake();
        return s;
    };

    private PinnedPost() {}

    /** The status code of the receiver's answer. Throws on a timeout, a refused connection or an answer that is not HTTP. */
    static int post(URI uri, InetAddress pinned, Map<String, String> headers, String body, Duration timeout, Wrap wrap) throws IOException {
        int port = uri.getPort() > 0 ? uri.getPort() : 443;
        int ms = (int) timeout.toMillis();
        try (Socket plain = new Socket()) {
            plain.connect(new InetSocketAddress(pinned, port), ms);
            plain.setSoTimeout(ms);
            try (Socket s = wrap.wrap(plain, uri.getHost(), port)) {
                s.setSoTimeout(ms);
                OutputStream out = s.getOutputStream();
                out.write(request(uri, headers, body));
                out.flush();
                return statusCode(readLine(s.getInputStream()));
            }
        }
    }

    /** The request bytes: request line, headers (the caller's cannot override the ones that frame the message), blank line, body. */
    static byte[] request(URI uri, Map<String, String> headers, String body) {
        byte[] b = body.getBytes(StandardCharsets.UTF_8);
        String path = (uri.getRawPath() == null || uri.getRawPath().isEmpty()) ? "/" : uri.getRawPath();
        if (uri.getRawQuery() != null) path += "?" + uri.getRawQuery();
        String host = uri.getPort() > 0 && uri.getPort() != 443 ? uri.getHost() + ":" + uri.getPort() : uri.getHost();
        Map<String, String> all = new LinkedHashMap<>();
        for (var e : headers.entrySet()) {
            String k = e.getKey().toLowerCase(java.util.Locale.ROOT);
            if (k.equals("host") || k.equals("content-length") || k.equals("connection") || k.equals("transfer-encoding")) continue;
            all.put(clean(e.getKey()), clean(e.getValue()));
        }
        StringBuilder sb = new StringBuilder("POST ").append(path).append(" HTTP/1.1\r\nHost: ").append(host).append("\r\n");
        all.forEach((k, v) -> sb.append(k).append(": ").append(v).append("\r\n"));
        sb.append("Content-Length: ").append(b.length).append("\r\nConnection: close\r\n\r\n");
        byte[] head = sb.toString().getBytes(StandardCharsets.ISO_8859_1);
        byte[] all2 = new byte[head.length + b.length];
        System.arraycopy(head, 0, all2, 0, head.length);
        System.arraycopy(b, 0, all2, head.length, b.length);
        return all2;
    }

    /** A line break in a header value would let one header become two. */
    static String clean(String s) { return s.replace("\r", " ").replace("\n", " "); }

    /** "HTTP/1.1 204 No Content" gives 204. */
    static int statusCode(String line) throws IOException {
        if (line == null || !line.startsWith("HTTP/")) throw new IOException("The receiver did not answer with HTTP");
        String[] p = line.split(" ", 3);
        if (p.length < 2) throw new IOException("The receiver did not answer with HTTP");
        try {
            int c = Integer.parseInt(p[1].trim());
            if (c < 100 || c > 599) throw new IOException("The receiver did not answer with HTTP");
            return c;
        } catch (NumberFormatException e) {
            throw new IOException("The receiver did not answer with HTTP");
        }
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        int c;
        while ((c = in.read()) != -1 && c != '\n' && buf.size() < 512) buf.write(c);
        return buf.toString(StandardCharsets.ISO_8859_1).trim();
    }
}
