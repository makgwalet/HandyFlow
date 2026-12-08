package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class DispatchRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);

    @Test
    void codeByMass() {
        assertThat(DispatchRules.requiredCode(3_210, false)).isEqualTo("B");
        assertThat(DispatchRules.requiredCode(3_500, false)).isEqualTo("B");
        assertThat(DispatchRules.requiredCode(3_501, false)).isEqualTo("C1");
        assertThat(DispatchRules.requiredCode(16_000, false)).isEqualTo("C1");
        assertThat(DispatchRules.requiredCode(16_001, false)).isEqualTo("C");
        assertThat(DispatchRules.requiredCode(26_000, true)).isEqualTo("EC");
        assertThat(DispatchRules.requiredCode(null, false)).isNull();
    }

    @Test
    void codeBDriverOnHeavyTruckIsStopped() {
        assertThat(DispatchRules.licenceCodeProblem("Thabo", "B", 3_210, false)).isNull();
        assertThat(DispatchRules.licenceCodeProblem("Thabo", "B", 16_000, false)).contains("needs code C1");
        assertThat(DispatchRules.licenceCodeProblem("Thabo", "b", 26_000, false)).contains("needs code C");
    }

    @Test
    void higherCodesCoverLowerOnes() {
        assertThat(DispatchRules.licenceCodeProblem("S", "C", 3_210, false)).isNull();
        assertThat(DispatchRules.licenceCodeProblem("S", "C", 12_000, false)).isNull();
        assertThat(DispatchRules.licenceCodeProblem("S", "C1", 26_000, false)).isNotNull();
        assertThat(DispatchRules.licenceCodeProblem("S", "EC", 26_000, true)).isNull();
    }

    @Test
    void trailerNeedsAnExtendedCode() {
        assertThat(DispatchRules.licenceCodeProblem("S", "C", 26_000, true)).contains("needs code EC");
        assertThat(DispatchRules.licenceCodeProblem("S", "EC1", 26_000, true)).isNotNull();
        assertThat(DispatchRules.licenceCodeProblem("S", "EB", 3_210, true)).isNull();
        assertThat(DispatchRules.licenceCodeProblem("S", "B", 3_210, true)).contains("needs code EB");
    }

    @Test
    void blankOrUnknownCodeIsStoppedOnlyWhenMassIsKnown() {
        assertThat(DispatchRules.licenceCodeProblem("S", null, 3_210, false)).contains("no recognised licence code");
        assertThat(DispatchRules.licenceCodeProblem("S", "XYZ", 3_210, false)).contains("XYZ");
        assertThat(DispatchRules.licenceCodeProblem("S", null, null, false)).isNull();
    }

    @Test
    void papersExpiredAreListed() {
        assertThat(DispatchRules.vehiclePapersProblems("JK 17 LP GP", TODAY.plusDays(5), TODAY.minusDays(17), TODAY.plusDays(100), TODAY))
                .singleElement().asString().contains("roadworthy certificate expired on 2026-11-20").doesNotContain("disc").doesNotContain("insurance");
        assertThat(DispatchRules.vehiclePapersProblems("X", TODAY.minusDays(1), TODAY.minusDays(1), TODAY.minusDays(1), TODAY))
                .singleElement().asString().contains("disc").contains("roadworthy").contains("insurance");
        assertThat(DispatchRules.vehiclePapersProblems("X", TODAY, TODAY, null, TODAY)).isEmpty();
        assertThat(DispatchRules.vehiclePapersProblems("X", null, null, null, TODAY)).isEmpty();
    }

    @Test
    void requiredPrdpNeedsADate() {
        assertThat(DispatchRules.prdpProblem("S", false, null, TODAY)).isNull();
        assertThat(DispatchRules.prdpProblem("S", true, null, TODAY)).contains("no expiry date");
        assertThat(DispatchRules.prdpProblem("S", true, TODAY.minusDays(1), TODAY)).contains("expired on");
        assertThat(DispatchRules.prdpProblem("S", true, TODAY, TODAY)).isNull();
    }
}
