package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyCandidateProfileRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    private static void validate(String status, String notice, String auth, LocalDate permit, BigDecimal salary, Integer years) {
        RecAgencyCandidateProfileRules.validate(status, notice, auth, permit, salary, years, null);
    }

    @Test
    void aSensibleProfileIsAccepted() {
        assertThatCode(() -> validate("ACTIVE", "ONE_MONTH", "WORK_PERMIT", TODAY.plusDays(200), new BigDecimal("45000"), 8)).doesNotThrowAnyException();
        assertThatCode(() -> validate("ACTIVE", null, null, null, null, null)).doesNotThrowAnyException();
        assertThatCode(() -> validate("ACTIVE", "", "", null, null, null)).doesNotThrowAnyException();
    }

    @Test
    void anErasedCandidateCannotBeChanged() {
        assertThatThrownBy(() -> validate("ERASED", null, null, null, null, null))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("erased");
    }

    @Test
    void unknownNoticePeriodOrAuthorisationIsRefused() {
        assertThatThrownBy(() -> validate("ACTIVE", "SOON", null, null, null, null)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> validate("ACTIVE", null, "MAYBE", null, null, null)).isInstanceOf(HandyFlowException.class);
    }

    @Test
    void aPermitDateOnlyMakesSenseForSomeoneHoldingAPermit() {
        assertThatThrownBy(() -> validate("ACTIVE", null, "SA_CITIZEN", TODAY.plusDays(10), null, null))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("work permit");
        assertThatThrownBy(() -> validate("ACTIVE", null, null, TODAY.plusDays(10), null, null)).isInstanceOf(HandyFlowException.class);
    }

    @Test
    void salaryAndExperienceMustBeSensible() {
        assertThatThrownBy(() -> validate("ACTIVE", null, null, null, new BigDecimal("-1"), null)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> validate("ACTIVE", null, null, null, null, -1)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> validate("ACTIVE", null, null, null, null, 61)).isInstanceOf(HandyFlowException.class);
        assertThatCode(() -> validate("ACTIVE", null, null, null, BigDecimal.ZERO, 0)).doesNotThrowAnyException();
    }

    @Test
    void completenessListsWhatIsMissingAndScoresTheRest() {
        var none = RecAgencyCandidateProfileRules.completeness(false, false, false, false, false, false, false, false, false, false);
        assertThat(none.pct()).isZero();
        assertThat(none.missing()).hasSize(10).contains("CV", "Notice period", "Right to work in South Africa");

        var all = RecAgencyCandidateProfileRules.completeness(true, true, true, true, true, true, true, true, true, true);
        assertThat(all.pct()).isEqualTo(100);
        assertThat(all.missing()).isEmpty();

        var some = RecAgencyCandidateProfileRules.completeness(true, true, true, true, true, false, false, false, false, true);
        assertThat(some.pct()).isEqualTo(60);
        assertThat(some.missing()).containsExactly("Highest qualification", "Notice period", "Expected salary", "Right to work in South Africa");
    }

    @Test
    void peopleWithoutTheRightToWorkAreFlaggedBeforeSubmission() {
        assertThat(RecAgencyCandidateProfileRules.warnings("NEEDS_PERMIT", null, TODAY)).hasSize(1)
                .allMatch(w -> w.contains("right to work"));
        assertThat(RecAgencyCandidateProfileRules.warnings("SA_CITIZEN", null, TODAY)).isEmpty();
        assertThat(RecAgencyCandidateProfileRules.warnings(null, null, TODAY)).isEmpty();
    }

    @Test
    void workPermitsAreCheckedAgainstTodaysDate() {
        assertThat(RecAgencyCandidateProfileRules.warnings("WORK_PERMIT", null, TODAY)).singleElement().asString().contains("no expiry");
        assertThat(RecAgencyCandidateProfileRules.warnings("WORK_PERMIT", TODAY.minusDays(1), TODAY)).singleElement().asString().contains("expired");
        assertThat(RecAgencyCandidateProfileRules.warnings("WORK_PERMIT", TODAY.plusDays(30), TODAY)).singleElement().asString().contains("30 days");
        assertThat(RecAgencyCandidateProfileRules.warnings("WORK_PERMIT", TODAY.plusDays(1), TODAY)).singleElement().asString().contains("1 day ");
        assertThat(RecAgencyCandidateProfileRules.warnings("WORK_PERMIT", TODAY.plusDays(91), TODAY)).isEmpty();
        assertThat(RecAgencyCandidateProfileRules.warnings("WORK_PERMIT", TODAY.plusDays(90), TODAY)).hasSize(1);
    }
}
