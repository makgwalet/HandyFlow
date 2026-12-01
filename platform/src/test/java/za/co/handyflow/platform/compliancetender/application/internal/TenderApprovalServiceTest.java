package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.compliancetender.application.internal.TenderApprovalRules.Stage;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PackageInputs;
import za.co.handyflow.platform.compliancetender.application.internal.submission.PackageInputsProvider;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.model.TenderApproval;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPackage;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPricing;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPricingLine;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderApprovalRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPackageRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPricingLineRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPricingRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRepository;
import za.co.handyflow.platform.compliancetender.dto.TenderApprovalResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The approval flow against in-memory stand-ins for the repositories: who may approve, what an approval covers, and that an approval ends the moment the work
 * under it changes. Not run when written; the first Maven run is the check.
 */
@ExtendWith(MockitoExtension.class)
class TenderApprovalServiceTest {

    private static final Set<String> PRICING_ROLE = Set.of("COMPLIANCE_PRICING_APPROVE");
    private static final Set<String> REVIEW_ROLE = Set.of("COMPLIANCE_TECHNICAL_REVIEW");
    private static final Set<String> FINAL_ROLE = Set.of("COMPLIANCE_PACKAGE_APPROVE");

    @Mock private TenderRepository tenderRepository;
    @Mock private TenderApprovalRepository approvals;
    @Mock private TenderPackageRepository packages;
    @Mock private TenderPricingRepository pricing;
    @Mock private TenderPricingLineRepository pricingLines;
    @Mock private PackageInputsProvider inputs;
    @Mock private AuditTrailFacade trail;

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID tenderId = UUID.randomUUID();
    private final UUID preparer = UUID.randomUUID(), manager = UUID.randomUUID(), reviewer = UUID.randomUUID(), director = UUID.randomUUID();

    private Tender tender;
    private final List<TenderApproval> stored = new ArrayList<>();
    private PackageInputs now = new PackageInputs("d1", "r1", "p1", "k1");
    private TenderApprovalService service;

    @BeforeEach
    void setUp() {
        tender = mock(Tender.class);
        lenient().when(tender.getId()).thenReturn(tenderId);
        lenient().when(tender.isPreparing()).thenReturn(true);
        lenient().when(tender.isRequiresPricing()).thenReturn(true);
        lenient().when(tender.isApprovalsRequired()).thenReturn(true);
        lenient().when(tender.getCreatedBy()).thenReturn(preparer);
        lenient().when(tender.getUpdatedBy()).thenReturn(preparer);
        lenient().when(tenderRepository.findByIdForTenant(tenant, tenderId)).thenReturn(Optional.of(tender));

        // newest first, like the real query
        lenient().when(approvals.findByTender(tenant, tenderId)).thenAnswer(i -> {
            List<TenderApproval> copy = new ArrayList<>(stored);
            java.util.Collections.reverse(copy);
            return copy;
        });
        lenient().when(approvals.save(any(TenderApproval.class))).thenAnswer(i -> {
            TenderApproval a = i.getArgument(0);
            if (!stored.contains(a)) stored.add(a);
            return a;
        });
        lenient().when(inputs.current(tenant, tender)).thenAnswer(i -> now);
        lenient().when(packages.findByTender(tenant, tenderId)).thenReturn(List.of());

        TenderPricing header = mock(TenderPricing.class);
        lenient().when(header.getCreatedBy()).thenReturn(preparer);
        lenient().when(header.getUpdatedBy()).thenReturn(preparer);
        lenient().when(pricing.findByTender(tenant, tenderId)).thenReturn(Optional.of(header));
        TenderPricingLine line = mock(TenderPricingLine.class);
        lenient().when(line.getCreatedBy()).thenReturn(preparer);
        lenient().when(pricingLines.findByTender(tenant, tenderId)).thenReturn(List.of(line));

        service = new TenderApprovalService(tenderRepository, approvals, packages, pricing, pricingLines, inputs, new TenderAuditLog(trail));
    }

    private TenderPackage packageBuiltFrom(PackageInputs from, boolean ready) {
        TenderPackage pkg = mock(TenderPackage.class);
        lenient().when(pkg.getId()).thenReturn(UUID.nameUUIDFromBytes("pkg".getBytes()));
        lenient().when(pkg.getFileSha256()).thenReturn("ab".repeat(32));
        lenient().when(pkg.getInputsFingerprint()).thenReturn(from.encode());
        lenient().when(pkg.isSubmissionReady()).thenReturn(ready);
        lenient().when(pkg.getCreatedBy()).thenReturn(preparer);
        lenient().when(packages.findByTender(tenant, tenderId)).thenReturn(List.of(pkg));
        return pkg;
    }

    private String stateOf(TenderApprovalResponse r, Stage stage) {
        return r.steps().stream().filter(s -> s.stage().equals(stage.name())).findFirst().orElseThrow().state();
    }

    @Test
    @DisplayName("a manager who did not prepare the pricing approves it, and the decision is audited")
    void managerApprovesPricing() {
        TenderApprovalResponse r = service.approve(tenant, tenderId, Stage.PRICING, "Checked against the BoQ", manager, PRICING_ROLE);
        assertThat(stateOf(r, Stage.PRICING)).isEqualTo("APPROVED");
        assertThat(stored).hasSize(1);
        assertThat(stored.get(0).getSubjectVersion()).isEqualTo("p1");
        assertThat(stored.get(0).getDecidedBy()).isEqualTo(manager);
        verify(trail).record(any(), org.mockito.ArgumentMatchers.eq("TENDER_APPROVAL_GIVEN"), anyString(), any(), any(), any());
    }

    @Test
    @DisplayName("the person who prepared the pricing cannot approve it, even holding the role")
    void preparerRefused() {
        assertThatThrownBy(() -> service.approve(tenant, tenderId, Stage.PRICING, null, preparer, PRICING_ROLE))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("prepared");
        assertThat(stored).isEmpty();
    }

    @Test
    @DisplayName("someone without the role is refused")
    void roleRequired() {
        assertThatThrownBy(() -> service.approve(tenant, tenderId, Stage.PRICING, null, manager, REVIEW_ROLE))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("Commercial Manager");
    }

    @Test
    @DisplayName("any change to the pricing ends the pricing approval, and says so in the history")
    void pricingChangeEndsApproval() {
        service.approve(tenant, tenderId, Stage.PRICING, null, manager, PRICING_ROLE);
        now = new PackageInputs("d1", "r1", "p2", "k1");

        TenderApprovalResponse r = service.status(tenant, tenderId);

        assertThat(stateOf(r, Stage.PRICING)).isEqualTo("INVALIDATED");
        assertThat(stored.get(0).getStatus()).isEqualTo(TenderApproval.INVALIDATED);
        assertThat(stored.get(0).getInvalidatedReason()).contains("pricing changed");
        assertThat(r.blockers()).anyMatch(b -> b.contains("no longer applies"));
        verify(trail).record(any(), org.mockito.ArgumentMatchers.eq("TENDER_APPROVAL_INVALIDATED"), anyString(), any(), any(), any());
    }

    @Test
    @DisplayName("a pricing change does not end the technical review, and a requirement change does not end the pricing approval")
    void changesEndOnlyWhatTheyTouch() {
        service.approve(tenant, tenderId, Stage.PRICING, null, manager, PRICING_ROLE);
        service.approve(tenant, tenderId, Stage.TECHNICAL_REVIEW, null, reviewer, REVIEW_ROLE);

        now = new PackageInputs("d1", "r2", "p1", "k1");   // a requirement changed
        TenderApprovalResponse r = service.status(tenant, tenderId);
        assertThat(stateOf(r, Stage.PRICING)).isEqualTo("APPROVED");
        assertThat(stateOf(r, Stage.TECHNICAL_REVIEW)).isEqualTo("INVALIDATED");
    }

    @Test
    @DisplayName("the final approval needs a ready, current package and both earlier approvals")
    void finalNeedsPrerequisites() {
        assertThatThrownBy(() -> service.approve(tenant, tenderId, Stage.FINAL_PACKAGE, null, director, FINAL_ROLE))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("No submission package").hasMessageContaining("pricing").hasMessageContaining("technical");
        packageBuiltFrom(now, false);
        assertThatThrownBy(() -> service.approve(tenant, tenderId, Stage.FINAL_PACKAGE, null, director, FINAL_ROLE))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("draft");
    }

    @Test
    @DisplayName("the final approval records the package, its SHA-256 and the approvals it rests on; the gate then clears")
    void finalApprovalRecordsThePackage() {
        TenderPackage pkg = packageBuiltFrom(now, true);
        service.approve(tenant, tenderId, Stage.PRICING, null, manager, PRICING_ROLE);
        service.approve(tenant, tenderId, Stage.TECHNICAL_REVIEW, null, reviewer, REVIEW_ROLE);
        TenderApprovalResponse r = service.approve(tenant, tenderId, Stage.FINAL_PACKAGE, "Approved for submission", director, FINAL_ROLE);

        assertThat(stateOf(r, Stage.FINAL_PACKAGE)).isEqualTo("APPROVED");
        TenderApproval fin = stored.get(2);
        assertThat(fin.getPackageId()).isEqualTo(pkg.getId());
        assertThat(fin.getPackageSha256()).isEqualTo("ab".repeat(32));
        assertThat(fin.getPricingApprovalId()).isEqualTo(stored.get(0).getId());
        assertThat(fin.getTechnicalApprovalId()).isEqualTo(stored.get(1).getId());
        assertThat(service.blockers(tenant, tender)).isEmpty();
        assertThat(service.submittedRecord(tenant, tenderId)).containsKeys("finalApprovalId", "approvedPackageId", "approvedPackageSha256", "pricingApprovalId", "technicalApprovalId");
    }

    @Test
    @DisplayName("whoever built the package cannot give its final approval")
    void packageBuilderCannotApproveFinal() {
        packageBuiltFrom(now, true);
        service.approve(tenant, tenderId, Stage.PRICING, null, manager, PRICING_ROLE);
        service.approve(tenant, tenderId, Stage.TECHNICAL_REVIEW, null, reviewer, REVIEW_ROLE);
        assertThatThrownBy(() -> service.approve(tenant, tenderId, Stage.FINAL_PACKAGE, null, preparer, FINAL_ROLE))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("prepared");
    }

    @Test
    @DisplayName("ending the pricing approval also ends the final approval that rested on it")
    void endingPricingEndsFinal() {
        packageBuiltFrom(now, true);
        service.approve(tenant, tenderId, Stage.PRICING, null, manager, PRICING_ROLE);
        service.approve(tenant, tenderId, Stage.TECHNICAL_REVIEW, null, reviewer, REVIEW_ROLE);
        service.approve(tenant, tenderId, Stage.FINAL_PACKAGE, null, director, FINAL_ROLE);

        now = new PackageInputs("d1", "r1", "p9", "k1");
        TenderApprovalResponse r = service.status(tenant, tenderId);

        assertThat(stateOf(r, Stage.PRICING)).isEqualTo("INVALIDATED");
        assertThat(stateOf(r, Stage.FINAL_PACKAGE)).isEqualTo("INVALIDATED");
        assertThat(service.blockers(tenant, tender)).hasSize(2);
    }

    @Test
    @DisplayName("rejecting ends any approval in force for that step, needs a reason, and ends the final approval too")
    void rejectionEndsApprovals() {
        packageBuiltFrom(now, true);
        service.approve(tenant, tenderId, Stage.PRICING, null, manager, PRICING_ROLE);
        service.approve(tenant, tenderId, Stage.TECHNICAL_REVIEW, null, reviewer, REVIEW_ROLE);
        service.approve(tenant, tenderId, Stage.FINAL_PACKAGE, null, director, FINAL_ROLE);

        assertThatThrownBy(() -> service.reject(tenant, tenderId, Stage.TECHNICAL_REVIEW, "no", reviewer, REVIEW_ROLE)).isInstanceOf(HandyFlowException.class);
        TenderApprovalResponse r = service.reject(tenant, tenderId, Stage.TECHNICAL_REVIEW, "Method statement has no traffic accommodation plan", reviewer, REVIEW_ROLE);

        assertThat(stateOf(r, Stage.TECHNICAL_REVIEW)).isEqualTo("REJECTED");
        assertThat(stateOf(r, Stage.FINAL_PACKAGE)).isEqualTo("INVALIDATED");
        assertThat(r.blockers()).anyMatch(b -> b.contains("was rejected"));
    }

    @Test
    @DisplayName("approving a step that is already approved as it stands is refused")
    void alreadyApproved() {
        service.approve(tenant, tenderId, Stage.TECHNICAL_REVIEW, null, reviewer, REVIEW_ROLE);
        assertThatThrownBy(() -> service.approve(tenant, tenderId, Stage.TECHNICAL_REVIEW, null, reviewer, REVIEW_ROLE))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("already approved");
    }

    @Test
    @DisplayName("nothing is approved once the tender is no longer being prepared")
    void lockedAfterSubmission() {
        when(tender.isPreparing()).thenReturn(false);
        assertThatThrownBy(() -> service.approve(tenant, tenderId, Stage.TECHNICAL_REVIEW, null, reviewer, REVIEW_ROLE))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("being prepared");
        verify(approvals, never()).save(any());
    }

    @Test
    @DisplayName("pricing cannot be approved when the tender needs no price, or when there are no price lines")
    void pricingNeedsLines() {
        when(pricingLines.findByTender(tenant, tenderId)).thenReturn(List.of());
        assertThatThrownBy(() -> service.approve(tenant, tenderId, Stage.PRICING, null, manager, PRICING_ROLE)).hasMessageContaining("no lines");
        when(tender.isRequiresPricing()).thenReturn(false);
        assertThatThrownBy(() -> service.approve(tenant, tenderId, Stage.PRICING, null, manager, PRICING_ROLE)).hasMessageContaining("does not need a price");
    }

    @Test
    @DisplayName("when approvals are not required for the tender nothing blocks, and switching them off needs a reason")
    void notRequired() {
        when(tender.isApprovalsRequired()).thenReturn(false);
        assertThat(service.blockers(tenant, tender)).isEmpty();
        when(tender.isApprovalsRequired()).thenReturn(true);
        assertThatThrownBy(() -> service.setRequired(tenant, tenderId, false, "short", director)).isInstanceOf(HandyFlowException.class);
        verify(tender, never()).setApprovalsRequired(false, director);
    }
}
