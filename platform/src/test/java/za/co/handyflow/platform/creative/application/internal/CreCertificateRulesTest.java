package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreCertificateRulesTest {

    private static final byte[] FILE = {1, 2, 3, 4};

    @Test @DisplayName("sha256 is the 64 character hex of the bytes")
    void sha() {
        assertThat(CreCertificateRules.sha256(FILE)).hasSize(64).matches("[0-9a-f]+");
        assertThat(CreCertificateRules.sha256(new byte[0])).isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    @Test @DisplayName("a matching checksum is verified, ignoring case")
    void verified() {
        String sum = CreCertificateRules.sha256(FILE);
        assertThat(CreCertificateRules.integrity(sum, FILE)).isEqualTo("VERIFIED");
        assertThat(CreCertificateRules.integrity(sum.toUpperCase(), FILE)).isEqualTo("VERIFIED");
    }

    @Test @DisplayName("changed bytes are a mismatch")
    void mismatch() {
        String sum = CreCertificateRules.sha256(FILE);
        assertThat(CreCertificateRules.integrity(sum, new byte[]{1, 2, 3, 5})).isEqualTo("MISMATCH");
    }

    @Test @DisplayName("no recorded checksum is never reported as verified, even with bytes or without")
    void notRecorded() {
        assertThat(CreCertificateRules.integrity(null, FILE)).isEqualTo("NOT_RECORDED");
        assertThat(CreCertificateRules.integrity(" ", FILE)).isEqualTo("NOT_RECORDED");
        assertThat(CreCertificateRules.integrity(null, null)).isEqualTo("NOT_RECORDED");
    }

    @Test @DisplayName("a recorded checksum with an unreadable file is unreadable, not verified")
    void unreadable() {
        assertThat(CreCertificateRules.integrity("abc", null)).isEqualTo("UNREADABLE");
    }

    @Test @DisplayName("every outcome has its own plain label and the mismatch one is a warning")
    void labels() {
        assertThat(CreCertificateRules.label("VERIFIED")).startsWith("Verified");
        assertThat(CreCertificateRules.label("MISMATCH")).startsWith("WARNING");
        assertThat(CreCertificateRules.label("NOT_RECORDED")).contains("before checksums");
        assertThat(CreCertificateRules.label("UNREADABLE")).contains("could not be read");
    }

    @Test @DisplayName("the reference is the first 8 characters of the proof id in upper case")
    void reference() {
        UUID id = UUID.fromString("abcdef12-3456-7890-abcd-ef1234567890");
        assertThat(CreCertificateRules.reference(id)).isEqualTo("ABCDEF12");
    }
}
