package za.co.handyflow.platform.compliancetender.application.internal.submission;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PackageRequirementCheckTest {

    private static PackagePlan readyPlan() {
        return new PackagePlan(List.of(), List.of(), List.of(), true, true);
    }

    @Test
    @DisplayName("with every mandatory requirement settled the plan is left as it was")
    void nothingOpen_planUnchanged() {
        PackagePlan plan = readyPlan();
        assertThat(TenderPackageService.withRequirementCheck(plan, 0)).isSameAs(plan);
    }

    @Test
    @DisplayName("open mandatory requirements keep the package buildable but never submission-ready, and say why")
    void openMandatory_notSubmissionReady() {
        PackagePlan result = TenderPackageService.withRequirementCheck(readyPlan(), 2);
        assertThat(result.canBuild()).isTrue();
        assertThat(result.submissionReady()).isFalse();
        assertThat(result.issues()).hasSize(1);
        assertThat(result.issues().get(0).code()).isEqualTo("MANDATORY_REQUIREMENTS_OPEN");
        assertThat(result.issues().get(0).blocking()).isFalse();
        assertThat(result.issues().get(0).message()).startsWith("2 mandatory requirements are");
    }
}
