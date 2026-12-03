package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.EvidenceFingerprint;
import za.co.handyflow.platform.internalaudit.application.internal.EvidenceFingerprint.Result;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class EvidenceFingerprintTest {
    @Test
    void knownSha256Value() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                EvidenceFingerprint.sha256Hex("abc".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void base64ContentGivesTheFingerprintOfTheDecodedFile() {
        String b64 = Base64.getEncoder().encodeToString("abc".getBytes(StandardCharsets.UTF_8));
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", EvidenceFingerprint.fromBase64(b64));
    }

    @Test
    void emptyOrBrokenContentHasNoFingerprint() {
        assertNull(EvidenceFingerprint.fromBase64(null));
        assertNull(EvidenceFingerprint.fromBase64("   "));
        assertNull(EvidenceFingerprint.fromBase64("not base64 !!"));
    }

    @Test
    void aChangedFileDoesNotMatch() {
        String was = EvidenceFingerprint.sha256Hex("abc".getBytes(StandardCharsets.UTF_8));
        String now = EvidenceFingerprint.sha256Hex("abd".getBytes(StandardCharsets.UTF_8));
        assertEquals(Result.MATCH, EvidenceFingerprint.compare(was, was));
        assertEquals(Result.MATCH, EvidenceFingerprint.compare(was.toUpperCase(), was));
        assertEquals(Result.MISMATCH, EvidenceFingerprint.compare(was, now));
    }

    @Test
    void anOldRowWithNoRecordedFingerprintIsReportedAsNotRecorded() {
        assertEquals(Result.NOT_RECORDED, EvidenceFingerprint.compare(null, "x"));
        assertEquals(Result.NOT_RECORDED, EvidenceFingerprint.compare("  ", "x"));
    }
}
