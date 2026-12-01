package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.compliancetender.application.internal.TenderApprovalRules.Stage;
import za.co.handyflow.platform.compliancetender.application.internal.TenderApprovalRules.State;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PackageInputs;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TenderApprovalRulesTest {

    private static final UUID ME = UUID.randomUUID(), OTHER = UUID.randomUUID();

    private static PackageInputs inputs(String details, String reqs, String price, String people) { return new PackageInputs(details, reqs, price, people); }

    // ── who may approve ──────────────────────────────────────────────────────

    @Test
    @DisplayName("someone with the role who did not prepare the work may approve")
    void independentApproverAllowed() {
        assertThat(TenderApprovalRules.approvalProblem(Stage.PRICING, OTHER, Set.of(ME), Set.of("COMPLIANCE_PRICING_APPROVE"))).isNull();
    }

    @Test
    @DisplayName("the preparer cannot approve their own pricing, even with the role")
    void preparerCannotApprove() {
        String problem = TenderApprovalRules.approvalProblem(Stage.PRICING, ME, Set.of(ME, OTHER), Set.of("COMPLIANCE_PRICING_APPROVE"));
        assertThat(problem).contains("prepared").contains("someone else");
    }

    @Test
    @DisplayName("each step needs its own authority: another step's role does not count")
    void eachStepNeedsItsOwnAuthority() {
        assertThat(TenderApprovalRules.approvalProblem(Stage.TECHNICAL_REVIEW, OTHER, Set.of(), Set.of("COMPLIANCE_PRICING_APPROVE"))).contains("Independent Reviewer");
        assertThat(TenderApprovalRules.approvalProblem(Stage.FINAL_PACKAGE, OTHER, Set.of(), Set.of("COMPLIANCE_ADMIN", "COMPLIANCE_MANAGE"))).contains("Authorised Final Approver");
        assertThat(TenderApprovalRules.approvalProblem(Stage.PRICING, OTHER, Set.of(), null)).contains("Commercial Manager");
    }

    @Test
    @DisplayName("an unidentified user cannot approve")
    void noUser() {
        assertThat(TenderApprovalRules.approvalProblem(Stage.PRICING, null, Set.of(), Set.of("COMPLIANCE_PRICING_APPROVE"))).isNotNull();
    }

    @Test
    @DisplayName("rejecting needs the role and a reason of at least ten characters, but not independence")
    void rejection() {
        Set<String> role = Set.of("COMPLIANCE_TECHNICAL_REVIEW");
        assertThat(TenderApprovalRules.rejectionProblem(Stage.TECHNICAL_REVIEW, role, "Method statement missing the traffic plan")).isNull();
        assertThat(TenderApprovalRules.rejectionProblem(Stage.TECHNICAL_REVIEW, role, "no")).contains("reason");
        assertThat(TenderApprovalRules.rejectionProblem(Stage.TECHNICAL_REVIEW, role, null)).contains("reason");
        assertThat(TenderApprovalRules.rejectionProblem(Stage.TECHNICAL_REVIEW, Set.of(), "A perfectly good reason")).contains("Independent Reviewer");
    }

    // ── what each approval covers ────────────────────────────────────────────

    @Test
    @DisplayName("the pricing subject follows the pricing fingerprint only")
    void pricingSubjectOnlyPricing() {
        assertThat(TenderApprovalRules.pricingSubject(inputs("d", "r", "p1", "k"))).isEqualTo("p1");
        assertThat(TenderApprovalRules.pricingSubject(inputs("d2", "r2", "p1", "k2"))).isEqualTo("p1");
    }

    @Test
    @DisplayName("the technical subject changes with details, requirements or personnel, and not with pricing")
    void technicalSubject() {
        String base = TenderApprovalRules.technicalSubject(inputs("d", "r", "p", "k"));
        assertThat(TenderApprovalRules.technicalSubject(inputs("d", "r", "OTHER", "k"))).isEqualTo(base);
        assertThat(TenderApprovalRules.technicalSubject(inputs("d2", "r", "p", "k"))).isNotEqualTo(base);
        assertThat(TenderApprovalRules.technicalSubject(inputs("d", "r2", "p", "k"))).isNotEqualTo(base);
        assertThat(TenderApprovalRules.technicalSubject(inputs("d", "r", "p", "k2"))).isNotEqualTo(base);
    }

    @Test
    @DisplayName("the final subject covers the package file, what it was built from, and both approvals under it")
    void finalSubject() {
        UUID pkg = UUID.randomUUID(), pa = UUID.randomUUID(), ta = UUID.randomUUID();
        PackageInputs in = inputs("d", "r", "p", "k");
        String base = TenderApprovalRules.finalSubject(pkg, "aa", in, pa, ta);
        assertThat(TenderApprovalRules.finalSubject(pkg, "aa", in, pa, ta)).isEqualTo(base);
        assertThat(TenderApprovalRules.finalSubject(UUID.randomUUID(), "aa", in, pa, ta)).isNotEqualTo(base);
        assertThat(TenderApprovalRules.finalSubject(pkg, "bb", in, pa, ta)).isNotEqualTo(base);
        assertThat(TenderApprovalRules.finalSubject(pkg, "aa", inputs("d", "r", "p2", "k"), pa, ta)).isNotEqualTo(base);
        assertThat(TenderApprovalRules.finalSubject(pkg, "aa", in, UUID.randomUUID(), ta)).isNotEqualTo(base);
        assertThat(TenderApprovalRules.finalSubject(pkg, "aa", in, pa, UUID.randomUUID())).isNotEqualTo(base);
        assertThat(TenderApprovalRules.finalSubject(null, null, in, pa, ta)).isNull();
    }

    // ── final approval prerequisites ─────────────────────────────────────────

    @Test
    @DisplayName("the final approval waits for a ready, current package and the other two approvals")
    void finalPrerequisites() {
        Map<Stage, State> done = Map.of(Stage.PRICING, State.APPROVED, Stage.TECHNICAL_REVIEW, State.APPROVED);
        assertThat(TenderApprovalRules.finalPrerequisites(true, true, true, false, done)).isEmpty();
        assertThat(TenderApprovalRules.finalPrerequisites(true, false, false, false, done)).hasSize(1).first().asString().contains("No submission package");
        assertThat(TenderApprovalRules.finalPrerequisites(true, true, false, true, done)).hasSize(2);
        assertThat(TenderApprovalRules.finalPrerequisites(true, true, true, false, Map.of())).hasSize(2);
        assertThat(TenderApprovalRules.finalPrerequisites(false, true, true, false, Map.of(Stage.TECHNICAL_REVIEW, State.APPROVED))).isEmpty();
    }

    // ── what blocks submission ───────────────────────────────────────────────

    @Test
    @DisplayName("nothing blocks when approvals are not required for the tender")
    void notRequired() {
        assertThat(TenderApprovalRules.blockers(false, true, Map.of())).isEmpty();
    }

    @Test
    @DisplayName("with no approvals every applicable step blocks, in order")
    void noneGiven() {
        List<String> b = TenderApprovalRules.blockers(true, true, Map.of());
        assertThat(b).hasSize(3);
        assertThat(b.get(0)).contains("Pricing approval").contains("Commercial Manager");
        assertThat(b.get(1)).contains("Technical response review");
        assertThat(b.get(2)).contains("Final package approval");
    }

    @Test
    @DisplayName("pricing is not asked for when the tender needs no price")
    void pricingNotNeeded() {
        assertThat(TenderApprovalRules.blockers(true, false, Map.of())).hasSize(2).noneMatch(s -> s.startsWith("Pricing approval"));
    }

    @Test
    @DisplayName("an ended approval and a rejection each say why they block")
    void endedAndRejected() {
        List<String> b = TenderApprovalRules.blockers(true, true, Map.of(Stage.PRICING, State.INVALIDATED, Stage.TECHNICAL_REVIEW, State.REJECTED, Stage.FINAL_PACKAGE, State.APPROVED));
        assertThat(b).hasSize(2);
        assertThat(b.get(0)).contains("no longer applies");
        assertThat(b.get(1)).contains("was rejected");
    }

    @Test
    @DisplayName("all steps approved: nothing blocks")
    void allApproved() {
        assertThat(TenderApprovalRules.blockers(true, true, Map.of(Stage.PRICING, State.APPROVED, Stage.TECHNICAL_REVIEW, State.APPROVED, Stage.FINAL_PACKAGE, State.APPROVED))).isEmpty();
    }
}
