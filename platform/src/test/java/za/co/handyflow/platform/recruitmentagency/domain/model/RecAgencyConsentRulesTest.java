package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Candidate consent: what is accepted, how long it lasts, and when a record counts as valid. */
class RecAgencyConsentRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    @Test
    void aConsentWithoutAnEndDateLastsTheDefaultPeriod() {
        assertThat(RecAgencyConsentRules.expiryFor(TODAY, null)).isEqualTo(TODAY.plusMonths(24));
        assertThat(RecAgencyConsentRules.expiryFor(TODAY, TODAY.plusMonths(6))).isEqualTo(TODAY.plusMonths(6));
    }

    @Test
    void goodDetailsAreAccepted() {
        assertThat(RecAgencyConsentRules.problem("SUBMISSION_TO_CLIENTS", "EMAIL", TODAY, null, TODAY)).isNull();
        assertThat(RecAgencyConsentRules.problem("TALENT_DATABASE", "VERBAL", TODAY.minusDays(3), TODAY.plusMonths(12), TODAY)).isNull();
    }

    @Test
    void badDetailsAreRefusedWithAReason() {
        assertThat(RecAgencyConsentRules.problem("SOMETHING", "EMAIL", TODAY, null, TODAY)).contains("agreed to");
        assertThat(RecAgencyConsentRules.problem("TALENT_DATABASE", "TELEPATHY", TODAY, null, TODAY)).contains("how");
        assertThat(RecAgencyConsentRules.problem("TALENT_DATABASE", "EMAIL", null, null, TODAY)).contains("date");
        assertThat(RecAgencyConsentRules.problem("TALENT_DATABASE", "EMAIL", TODAY.plusDays(1), null, TODAY)).contains("future");
        assertThat(RecAgencyConsentRules.problem("TALENT_DATABASE", "EMAIL", TODAY, TODAY.minusDays(1), TODAY)).contains("end date");
        assertThat(RecAgencyConsentRules.problem("TALENT_DATABASE", "EMAIL", TODAY, TODAY.plusMonths(61), TODAY)).contains("60 months");
    }

    @Test
    void aConsentIsValidOnlyInsideItsDatesAndNotWhenWithdrawn() {
        RecAgencyCandidateConsent c = RecAgencyCandidateConsent.record(UUID.randomUUID(), UUID.randomUUID(), "SUBMISSION_TO_CLIENTS",
                "EMAIL", "email 1 Dec", TODAY, TODAY.plusMonths(6), UUID.randomUUID(), "Sam");
        assertThat(c.isValidOn(TODAY)).isTrue();
        assertThat(c.isValidOn(TODAY.plusMonths(6))).isTrue();
        assertThat(c.isValidOn(TODAY.plusMonths(6).plusDays(1))).isFalse();
        assertThat(c.isValidOn(TODAY.minusDays(1))).isFalse();
        c.withdraw("Candidate asked", UUID.randomUUID());
        assertThat(c.isValidOn(TODAY)).isFalse();
        assertThat(c.getStatementVersion()).isEqualTo(RecAgencyConsentRules.VERSION);
        assertThat(c.getStatementText()).isEqualTo(RecAgencyConsentRules.STATEMENT);
    }
}
