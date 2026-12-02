package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Client agreements: what is valid, when one can be relied on, and which changes are allowed. */
class RecAgencyAgreementRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    private static String problem(String type, String title, String fee, Integer guarantee, Integer terms, LocalDate from, LocalDate to) {
        return RecAgencyAgreementRules.problem(type, title, fee == null ? null : new BigDecimal(fee), guarantee, terms, from, to);
    }

    private static void refused(Runnable r, String code) {
        assertThatThrownBy(r::run).isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    @Test
    void aCompleteAgreementIsAccepted() {
        assertThat(problem("TERMS_OF_BUSINESS", "Terms 2026", "17.5", 90, 30, TODAY, TODAY.plusYears(1))).isNull();
        assertThat(problem("RETAINER", "Retainer", null, null, null, TODAY, null)).isNull(); // open-ended, no figures yet
    }

    @Test
    void badDetailsAreRefusedWithAReason() {
        assertThat(problem("NONSENSE", "x", null, null, null, TODAY, null)).contains("type");
        assertThat(problem("RETAINER", " ", null, null, null, TODAY, null)).contains("title");
        assertThat(problem("RETAINER", "x", null, null, null, null, null)).contains("starts");
        assertThat(problem("RETAINER", "x", null, null, null, TODAY, TODAY.minusDays(1))).contains("end date");
        assertThat(problem("RETAINER", "x", "100.01", null, null, TODAY, null)).contains("0% and 100%");
        assertThat(problem("RETAINER", "x", "-1", null, null, TODAY, null)).contains("0% and 100%");
        assertThat(problem("RETAINER", "x", null, -1, null, TODAY, null)).contains("guarantee");
        assertThat(problem("RETAINER", "x", null, null, -5, TODAY, null)).contains("payment terms");
    }

    @Test
    void anAgreementIsInForceOnlyWhenActiveAndWithinItsDates() {
        assertThat(RecAgencyAgreementRules.inForce("ACTIVE", TODAY.minusDays(1), TODAY.plusDays(1), TODAY)).isTrue();
        assertThat(RecAgencyAgreementRules.inForce("ACTIVE", TODAY, TODAY, TODAY)).isTrue();          // both ends count
        assertThat(RecAgencyAgreementRules.inForce("ACTIVE", TODAY.minusDays(5), null, TODAY)).isTrue();
        assertThat(RecAgencyAgreementRules.inForce("ACTIVE", TODAY.plusDays(1), null, TODAY)).isFalse(); // not started
        assertThat(RecAgencyAgreementRules.inForce("ACTIVE", TODAY.minusDays(9), TODAY.minusDays(1), TODAY)).isFalse(); // ended
        assertThat(RecAgencyAgreementRules.inForce("DRAFT", TODAY.minusDays(1), null, TODAY)).isFalse();
        assertThat(RecAgencyAgreementRules.inForce("TERMINATED", TODAY.minusDays(1), null, TODAY)).isFalse();
    }

    @Test
    void onlyADraftCanBeEditedOrActivated() {
        RecAgencyAgreementRules.checkEdit("DRAFT");
        refused(() -> RecAgencyAgreementRules.checkEdit("ACTIVE"), "AGREEMENT_NOT_DRAFT");
        RecAgencyAgreementRules.checkActivate("DRAFT", null, TODAY);
        RecAgencyAgreementRules.checkActivate("DRAFT", TODAY, TODAY);
        refused(() -> RecAgencyAgreementRules.checkActivate("ACTIVE", null, TODAY), "AGREEMENT_NOT_DRAFT");
        refused(() -> RecAgencyAgreementRules.checkActivate("TERMINATED", null, TODAY), "AGREEMENT_NOT_DRAFT");
        refused(() -> RecAgencyAgreementRules.checkActivate("DRAFT", TODAY.minusDays(1), TODAY), "AGREEMENT_EXPIRED");
    }

    @Test
    void onlyAnActiveAgreementCanBeTerminated() {
        RecAgencyAgreementRules.checkTerminate("ACTIVE");
        refused(() -> RecAgencyAgreementRules.checkTerminate("DRAFT"), "AGREEMENT_NOT_ACTIVE");
        refused(() -> RecAgencyAgreementRules.checkTerminate("TERMINATED"), "AGREEMENT_NOT_ACTIVE");
    }
}
