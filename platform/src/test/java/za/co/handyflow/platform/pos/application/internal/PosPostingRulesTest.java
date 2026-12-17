package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PosPostingRulesTest {

    @Test void theFourOutcomes() {
        assertThat(PosPostingRules.notDue().status()).isEqualTo("NOT_DUE");
        assertThat(PosPostingRules.posted().status()).isEqualTo("POSTED");
        assertThat(PosPostingRules.skipped().status()).isEqualTo("SKIPPED");
        assertThat(PosPostingRules.failed("x").status()).isEqualTo("FAILED");
        assertThat(PosPostingRules.posted().error()).isNull();
    }

    @Test void aFailureAlwaysSaysSomethingAndIsCutToWhatTheColumnHolds() {
        assertThat(PosPostingRules.failed(null).error()).isNotBlank();
        assertThat(PosPostingRules.failed("   ").error()).isNotBlank();
        assertThat(PosPostingRules.failed(" reason ").error()).isEqualTo("reason");
        assertThat(PosPostingRules.failed("x".repeat(900)).error()).hasSize(500);
    }

    @Test void onlyFailedSessionsNeedAttention() {
        assertThat(PosPostingRules.needsAttention("FAILED")).isTrue();
        for (String s : new String[]{"POSTED", "NOT_DUE", "SKIPPED", null}) assertThat(PosPostingRules.needsAttention(s)).isFalse();
    }

    @Test void aClosedSessionWithNoRecordIsNeverAttemptedAndAnythingElseIsNot() {
        assertThat(PosPostingRules.neverAttempted(true, null)).isTrue();
        assertThat(PosPostingRules.neverAttempted(true, " ")).isTrue();
        assertThat(PosPostingRules.neverAttempted(false, null)).isFalse();      // still open
        for (String s : new String[]{"POSTED", "NOT_DUE", "SKIPPED", "FAILED"}) assertThat(PosPostingRules.neverAttempted(true, s)).isFalse();
    }

    @Test void aPostWithTheJournalKeepsItsIdAndTotal() {
        java.util.UUID id = java.util.UUID.randomUUID();
        var o = PosPostingRules.posted(id, new java.math.BigDecimal("115.00"));
        assertThat(o.status()).isEqualTo("POSTED");
        assertThat(o.entryId()).isEqualTo(id);
        assertThat(o.total()).isEqualByComparingTo("115.00");
        assertThat(PosPostingRules.posted().entryId()).isNull();
    }

    @Test void aDifferenceIsFoundInCentsIgnoringTheSignAndUnknownIsNotADifference() {
        var d = (java.util.function.BiFunction<String, String, Boolean>) (a, b) ->
                PosPostingRules.differs(a == null ? null : new java.math.BigDecimal(a), b == null ? null : new java.math.BigDecimal(b));
        assertThat(d.apply("115.00", "115")).isFalse();
        assertThat(d.apply("115.00", "-115.00")).isFalse();
        assertThat(d.apply("115.00", "115.01")).isTrue();
        assertThat(d.apply("115.00", "0")).isTrue();
        assertThat(d.apply(null, "115.00")).isFalse();
        assertThat(d.apply("115.00", null)).isFalse();
    }

    @Test void aShiftStillPendingAfterTheGraceIsStaleAndANewOneIsNot() {
        java.time.Instant now = java.time.Instant.parse("2026-12-17T10:00:00Z");
        assertThat(PosPostingRules.stalePending("PENDING", now.minus(java.time.Duration.ofMinutes(11)), now)).isTrue();
        assertThat(PosPostingRules.stalePending("PENDING", now.minus(java.time.Duration.ofMinutes(5)), now)).isFalse();
        assertThat(PosPostingRules.stalePending("POSTED", now.minus(java.time.Duration.ofDays(1)), now)).isFalse();
        assertThat(PosPostingRules.stalePending("PENDING", null, now)).isFalse();
    }

    @Test void theJournalDateIsTheDayOfPostingUnlessTheBusinessAsksForTheShiftDay() {
        java.time.LocalDate today = java.time.LocalDate.of(2026, 12, 24);
        java.time.Instant closed = java.time.Instant.parse("2026-12-17T22:30:00Z");   // 00:30 on the 18th in South Africa
        assertThat(PosPostingRules.journalDate(false, closed, today)).isEqualTo(today);
        assertThat(PosPostingRules.journalDate(true, closed, today)).isEqualTo(java.time.LocalDate.of(2026, 12, 18));
        assertThat(PosPostingRules.journalDate(true, null, today)).isEqualTo(today);
    }
}
