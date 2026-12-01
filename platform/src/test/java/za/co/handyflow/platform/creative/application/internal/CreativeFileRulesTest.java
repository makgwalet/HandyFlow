package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;

class CreativeFileRulesTest {

    private static byte[] png() { return new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0}; }
    private static byte[] jpeg() { return new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0}; }
    private static byte[] pdf() { return "%PDF-1.7\n".getBytes(StandardCharsets.ISO_8859_1); }
    private static byte[] gif() { return "GIF89a\u0001\u0000".getBytes(StandardCharsets.ISO_8859_1); }
    private static byte[] webp() { return "RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".getBytes(StandardCharsets.ISO_8859_1); }
    private static byte[] mp4() { return new byte[]{0, 0, 0, 0x18, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'}; }
    private static byte[] webm() { return new byte[]{0x1A, 0x45, (byte) 0xDF, (byte) 0xA3, 0, 0}; }

    @Test @DisplayName("each accepted type passes when the bytes match the name")
    void acceptedTypes() {
        assertThat(CreativeFileRules.problem("a.png", png())).isNull();
        assertThat(CreativeFileRules.problem("a.JPG", jpeg())).isNull();
        assertThat(CreativeFileRules.problem("a.jpeg", jpeg())).isNull();
        assertThat(CreativeFileRules.problem("a.pdf", pdf())).isNull();
        assertThat(CreativeFileRules.problem("a.gif", gif())).isNull();
        assertThat(CreativeFileRules.problem("a.webp", webp())).isNull();
        assertThat(CreativeFileRules.problem("a.mp4", mp4())).isNull();
        assertThat(CreativeFileRules.problem("a.mov", mp4())).isNull();
        assertThat(CreativeFileRules.problem("a.webm", webm())).isNull();
    }

    @Test @DisplayName("a file whose contents do not match its name is refused")
    void mismatch() {
        assertThat(CreativeFileRules.problem("a.png", pdf())).contains("not a PNG");
        assertThat(CreativeFileRules.problem("a.pdf", png())).contains("not a PDF");
        assertThat(CreativeFileRules.problem("a.mp4", png())).contains("not a MP4");
        assertThat(CreativeFileRules.problem("a.gif", webp())).isNotNull();
    }

    @Test @DisplayName("programs are refused whatever they are called")
    void programs() {
        byte[] exe = {'M', 'Z', 0, 0, 0, 0};
        assertThat(CreativeFileRules.problem("logo.png", exe)).contains("program");
        assertThat(CreativeFileRules.problem("logo.mp4", "#!/bin/sh\n".getBytes(StandardCharsets.ISO_8859_1))).contains("program");
    }

    @Test @DisplayName("svg, html and anything not on the list are refused by name")
    void notOnList() {
        byte[] svg = "<svg xmlns='http://www.w3.org/2000/svg'><script>alert(1)</script></svg>".getBytes(StandardCharsets.UTF_8);
        assertThat(CreativeFileRules.problem("logo.svg", svg)).contains("must end in");
        assertThat(CreativeFileRules.problem("page.html", svg)).contains("must end in");
        assertThat(CreativeFileRules.problem("noextension", png())).contains("must end in");
        assertThat(CreativeFileRules.problem(null, png())).contains("must end in");
    }

    @Test @DisplayName("empty, missing and oversize files are refused")
    void sizes() {
        assertThat(CreativeFileRules.problem("a.png", new byte[0])).contains("empty");
        assertThat(CreativeFileRules.problem("a.png", null)).contains("could not be read");
        byte[] big = new byte[(int) CreativeFileRules.MAX_BYTES + 1];
        System.arraycopy(png(), 0, big, 0, png().length);
        assertThat(CreativeFileRules.problem("a.png", big)).contains("larger than 50 MB");
    }

    @Test @DisplayName("the content type comes from the file name, never from the sender")
    void contentType() {
        assertThat(CreativeFileRules.contentTypeFor("a.MOV")).isEqualTo("video/quicktime");
        assertThat(CreativeFileRules.contentTypeFor("a.svg")).isNull();
        assertThat(CreativeFileRules.safeContentType("old.svg")).isEqualTo("application/octet-stream");
        assertThat(CreativeFileRules.inlineAllowed("old.svg")).isFalse();
        assertThat(CreativeFileRules.inlineAllowed("a.pdf")).isTrue();
    }

    @Test @DisplayName("base64 decoding tolerates a data-URI prefix and line breaks, and returns null for rubbish")
    void decoding() {
        String b64 = Base64.getEncoder().encodeToString(png());
        assertThat(CreativeFileRules.decode(b64)).isEqualTo(png());
        assertThat(CreativeFileRules.decode("data:image/png;base64," + b64)).isEqualTo(png());
        assertThat(CreativeFileRules.decode(b64.substring(0, 8) + "\n" + b64.substring(8))).isEqualTo(png());
        assertThat(CreativeFileRules.decode("!!!not base64!!!")).isNull();
        assertThat(CreativeFileRules.decode(null)).isNull();
    }

    @Test @DisplayName("a preview must be a small PNG or JPEG")
    void thumbnails() {
        assertThat(CreativeFileRules.thumbnailProblem(png())).isNull();
        assertThat(CreativeFileRules.thumbnailProblem(jpeg())).isNull();
        assertThat(CreativeFileRules.thumbnailContentType(png())).isEqualTo("image/png");
        assertThat(CreativeFileRules.thumbnailContentType(jpeg())).isEqualTo("image/jpeg");
        assertThat(CreativeFileRules.thumbnailProblem(pdf())).contains("PNG or JPEG");
        assertThat(CreativeFileRules.thumbnailProblem(new byte[0])).contains("empty");
        assertThat(CreativeFileRules.thumbnailProblem(new byte[(int) CreativeFileRules.MAX_THUMBNAIL_BYTES + 1])).contains("larger than 2 MB");
    }
}
