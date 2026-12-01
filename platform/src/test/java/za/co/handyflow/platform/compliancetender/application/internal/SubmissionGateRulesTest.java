package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.compliancetender.application.internal.SubmissionGateRules.PackageFacts;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SubmissionGateRulesTest {

    private static final PackageFacts READY = new PackageFacts(3, true, false, List.of());

    @Test
    @DisplayName("all requirements met or not applicable and a current, ready package: nothing in the way")
    void clean() {
        assertThat(SubmissionGateRules.issues(List.of("MET", "NOT_APPLICABLE"), READY)).isEmpty();
    }

    @Test
    @DisplayName("missing and unreviewed requirements are counted separately, singular and plural")
    void requirementCounts() {
        assertThat(SubmissionGateRules.issues(List.of("MISSING", "PENDING_REVIEW", "PENDING_REVIEW", "MET"), READY))
                .containsExactly("1 requirement is marked Missing.", "2 requirements have not been reviewed yet.");
    }

    @Test
    @DisplayName("no package at all is an issue")
    void noPackage() {
        assertThat(SubmissionGateRules.issues(List.of("MET"), null)).containsExactly("No submission package has been built for this tender.");
    }

    @Test
    @DisplayName("a draft package and an out-of-date package are both reported, with the reasons")
    void draftAndOutOfDate() {
        var facts = new PackageFacts(2, false, true, List.of("The pricing changed", "A document was replaced"));
        assertThat(SubmissionGateRules.issues(List.of(), facts)).containsExactly(
                "The newest package (version 2) is a draft and is not marked ready to submit.",
                "The newest package (version 2) is out of date. The pricing changed. A document was replaced.");
    }

    @Test
    @DisplayName("a reason must be at least ten characters once trimmed")
    void reason() {
        assertThat(SubmissionGateRules.hasReason(null)).isFalse();
        assertThat(SubmissionGateRules.hasReason("   short   ")).isFalse();
        assertThat(SubmissionGateRules.hasReason("Authority accepts the late CIDB letter")).isTrue();
    }
}
