package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class DeskAttachmentRulesTest {

    private static byte[] pdf() { return "%PDF-1.4\n1 0 obj".getBytes(StandardCharsets.ISO_8859_1); }
    private static byte[] png() { return new byte[]{(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0}; }

    @Test
    void namesAreMadeSafe() {
        assertThat(DeskAttachmentRules.safeName("../../etc/passwd")).isEqualTo("passwd");
        assertThat(DeskAttachmentRules.safeName("C:\\Users\\a\\scan.pdf")).isEqualTo("scan.pdf");
        assertThat(DeskAttachmentRules.safeName("  .hidden.pdf")).isEqualTo("hidden.pdf");
        assertThat(DeskAttachmentRules.safeName("a\r\nb<c>.png")).isEqualTo("a b c .png");
        assertThat(DeskAttachmentRules.safeName(null)).isEqualTo("file");
        assertThat(DeskAttachmentRules.safeName("...")).isEqualTo("file");
        String longName = DeskAttachmentRules.safeName("x".repeat(300) + ".pdf");
        assertThat(longName).hasSize(150).endsWith(".pdf");
    }

    @Test
    void onlyRealDocumentsAndImagesPass() {
        assertThat(DeskAttachmentRules.problem("a.pdf", pdf(), false)).isNull();
        assertThat(DeskAttachmentRules.problem("a.png", png(), true)).isNull();
        assertThat(DeskAttachmentRules.problem("a.pdf", new byte[0], false)).isEqualTo("The file is empty.");
        assertThat(DeskAttachmentRules.problem("a.pdf", "MZ\u0090\u0000program".getBytes(StandardCharsets.ISO_8859_1), false)).isNotNull();
        assertThat(DeskAttachmentRules.problem("a.pdf", png(), false)).isNotNull();       // named like a PDF, is an image
        assertThat(DeskAttachmentRules.problem("a.exe", pdf(), false)).isNotNull();
        assertThat(DeskAttachmentRules.problem("notes.txt", "hello".getBytes(), false)).isNotNull();
    }

    @Test
    void customersHaveTighterLimits() {
        byte[] big = new byte[6 * 1024 * 1024];
        System.arraycopy(pdf(), 0, big, 0, 8);
        assertThat(DeskAttachmentRules.problem("a.pdf", big, true)).contains("maximum 5 MB");
        assertThat(DeskAttachmentRules.problem("a.pdf", big, false)).isNull();
        assertThat(DeskAttachmentRules.limitProblem(19, 0, false)).isNull();
        assertThat(DeskAttachmentRules.limitProblem(20, 0, false)).isNotNull();
        assertThat(DeskAttachmentRules.limitProblem(5, 10, true)).isNotNull();
        assertThat(DeskAttachmentRules.limitProblem(5, 10, false)).isNull();
    }

    @Test
    void contentTypeComesFromTheBytes() {
        assertThat(DeskAttachmentRules.contentTypeFor("a.pdf", pdf())).isEqualTo("application/pdf");
        assertThat(DeskAttachmentRules.contentTypeFor("a.png", png())).isEqualTo("image/png");
        assertThat(DeskAttachmentRules.contentTypeFor("a.html", "<html>".getBytes())).isEqualTo("application/octet-stream");
    }
}
