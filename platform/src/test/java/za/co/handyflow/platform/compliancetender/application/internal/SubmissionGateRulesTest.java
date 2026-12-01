package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.compliancetender.application.internal.SubmissionGateRules.PackageFacts;
import za.co.handyflow.platform.compliancetender.application.internal.SubmissionGateRules.RequirementFacts;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class SubmissionGateRulesTest {

    private static final PackageFacts READY = new PackageFacts(3, true, false, List.of());

    private static RequirementFacts mandatory(String name, String status) { return new RequirementFacts(name, status, true, false); }
    private static RequirementFacts optional(String name, String status) { return new RequirementFacts(name, status, false, false); }
    private static RequirementFacts disqualifying(String name, String status) { return new RequirementFacts(name, status, true, true); }

    @Test
    @DisplayName("everything met or not applicable and a current, ready package: nothing in the way")
    void clean() {
        var a = SubmissionGateRules.assess(List.of(mandatory("A", "MET"), optional("B", "NOT_APPLICABLE")), READY);
        assertThat(a.blockers()).isEmpty();
        assertThat(a.overridable()).isEmpty();
        assertThat(a.notes()).isEmpty();
    }

    @Test
    @DisplayName("mandatory requirements that are missing or unreviewed are blockers, counted separately, singular and plural")
    void mandatoryRequirementsBlock() {
        var a = SubmissionGateRules.assess(List.of(mandatory("A", "MISSING"), mandatory("B", "PENDING_REVIEW"), mandatory("C", "PENDING_REVIEW"), mandatory("D", "MET")), READY);
        assertThat(a.blockers()).containsExactly("1 mandatory requirement is marked Missing.", "2 mandatory requirements have not been reviewed yet.");
        assertThat(a.overridable()).isEmpty();
    }

    @Test
    @DisplayName("optional requirements that are still open only produce a note, never a blocker")
    void optionalRequirementsOnlyNote() {
        var a = SubmissionGateRules.assess(List.of(optional("A", "MISSING"), optional("B", "PENDING_REVIEW"), mandatory("C", "MET")), READY);
        assertThat(a.blockers()).isEmpty();
        assertThat(a.overridable()).isEmpty();
        assertThat(a.notes()).containsExactly("2 optional requirements are still open.");
    }

    @Test
    @DisplayName("a disqualifying requirement that is not met says the bid would be ineligible, and is not also counted as an ordinary mandatory one")
    void disqualifyingRequirementBlocks() {
        var a = SubmissionGateRules.assess(List.of(disqualifying("Valid tax clearance", "MISSING"), mandatory("B", "MET")), READY);
        assertThat(a.blockers()).containsExactly("1 disqualifying requirement is not met (Valid tax clearance), so the bid would be ineligible.");
    }

    @Test
    @DisplayName("a line that is disqualifying but marked optional still blocks, because the two flags are separate")
    void disqualifyingOptionalStillBlocks() {
        var a = SubmissionGateRules.assess(List.of(new RequirementFacts("CIDB grade", "PENDING_REVIEW", false, true)), READY);
        assertThat(a.blockers()).hasSize(1);
        assertThat(a.notes()).isEmpty();
    }

    @Test
    @DisplayName("more than three disqualifying names are shortened")
    void manyNamesShortened() {
        var list = List.of(disqualifying("A", "MISSING"), disqualifying("B", "MISSING"), disqualifying("C", "MISSING"), disqualifying("D", "MISSING"), disqualifying("E", "MISSING"));
        assertThat(SubmissionGateRules.assess(list, READY).blockers().get(0)).startsWith("5 disqualifying requirements are not met (A; B; C; and 2 more)");
    }

    @Test
    @DisplayName("no package at all is an overridable issue, not a blocker")
    void noPackage() {
        var a = SubmissionGateRules.assess(List.of(mandatory("A", "MET")), null);
        assertThat(a.blockers()).isEmpty();
        assertThat(a.overridable()).containsExactly("No submission package has been built for this tender.");
    }

    @Test
    @DisplayName("a draft package and an out-of-date package are both reported, with the reasons")
    void draftAndOutOfDate() {
        var facts = new PackageFacts(2, false, true, List.of("The pricing changed", "A document was replaced"));
        assertThat(SubmissionGateRules.assess(List.of(), facts).overridable()).containsExactly(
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
