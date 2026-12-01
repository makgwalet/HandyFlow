package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SubmissionRecordRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-10T10:00:00Z");

    @Test
    @DisplayName("a complete record has no problem")
    void fine() {
        assertThat(SubmissionRecordRules.problemWithNewRecord("PORTAL", "etenders.gov.za", NOW.minusSeconds(3600), NOW)).isNull();
    }

    @Test
    @DisplayName("method, destination and time are each required, and the method must be one of the known ones")
    void required() {
        assertThat(SubmissionRecordRules.problemWithNewRecord(null, "x", NOW, NOW)).contains("how the tender was submitted");
        assertThat(SubmissionRecordRules.problemWithNewRecord("PIGEON", "x", NOW, NOW)).contains("how the tender was submitted");
        assertThat(SubmissionRecordRules.problemWithNewRecord("EMAIL", "  ", NOW, NOW)).contains("where it was submitted");
        assertThat(SubmissionRecordRules.problemWithNewRecord("EMAIL", "bids@city.gov.za", null, NOW)).contains("when");
    }

    @Test
    @DisplayName("a submission time more than five minutes in the future is refused, a few seconds ahead is tolerated")
    void future() {
        assertThat(SubmissionRecordRules.problemWithNewRecord("EMAIL", "a@b.za", NOW.plusSeconds(600), NOW)).contains("future");
        assertThat(SubmissionRecordRules.problemWithNewRecord("EMAIL", "a@b.za", NOW.plusSeconds(30), NOW)).isNull();
    }

    @Test
    @DisplayName("a confirmed receipt means no further record may be added; anything else allows one")
    void duplicates() {
        assertThat(SubmissionRecordRules.mayRecordAnother(List.of("FAILED", "SUPERSEDED"))).isTrue();
        assertThat(SubmissionRecordRules.mayRecordAnother(List.of("SUBMITTED"))).isTrue();
        assertThat(SubmissionRecordRules.mayRecordAnother(List.of("RECEIPT_CONFIRMED", "SUPERSEDED"))).isFalse();
    }

    @Test
    @DisplayName("only a record still waiting for proof can be confirmed or failed")
    void awaiting() {
        assertThat(SubmissionRecordRules.awaitingProof("SUBMITTED")).isTrue();
        assertThat(SubmissionRecordRules.awaitingProof("RECEIPT_CONFIRMED")).isFalse();
        assertThat(SubmissionRecordRules.awaitingProof("FAILED")).isFalse();
    }

    @Test
    @DisplayName("a receipt must be a non-empty PDF, PNG or JPEG of at most 10 MB")
    void receipt() {
        assertThat(SubmissionRecordRules.problemWithReceipt("application/pdf", 1000)).isNull();
        assertThat(SubmissionRecordRules.problemWithReceipt("image/jpeg; charset=binary", 1000)).isNull();
        assertThat(SubmissionRecordRules.problemWithReceipt("application/pdf", 0)).contains("empty");
        assertThat(SubmissionRecordRules.problemWithReceipt("application/pdf", 11L * 1024 * 1024)).contains("10 MB");
        assertThat(SubmissionRecordRules.problemWithReceipt("text/html", 1000)).contains("PDF, PNG or JPEG");
        assertThat(SubmissionRecordRules.problemWithReceipt(null, 1000)).contains("PDF, PNG or JPEG");
    }

    @Test
    @DisplayName("a failure reason needs five characters once trimmed")
    void failureReason() {
        assertThat(SubmissionRecordRules.hasFailureReason(" no ")).isFalse();
        assertThat(SubmissionRecordRules.hasFailureReason("Portal rejected the file")).isTrue();
    }
}
