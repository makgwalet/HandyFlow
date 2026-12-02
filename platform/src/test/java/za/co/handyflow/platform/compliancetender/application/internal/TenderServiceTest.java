package za.co.handyflow.platform.compliancetender.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRequirementRepository;
import za.co.handyflow.platform.compliancetender.dto.CreateTenderRequest;
import za.co.handyflow.platform.compliancetender.dto.CreateTenderRequirementRequest;
import za.co.handyflow.platform.compliancetender.dto.TransitionTenderRequest;
import za.co.handyflow.platform.compliancetender.dto.UpdateTenderRequest;
import za.co.handyflow.platform.compliancetender.dto.UpdateTenderRequirementFlagsRequest;
import za.co.handyflow.platform.compliancetender.dto.UpdateTenderRequirementRequest;
import za.co.handyflow.platform.compliancetender.domain.model.TenderRequirement;
import java.util.List;
import za.co.handyflow.platform.identity.TenantNumberingFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

import za.co.handyflow.platform.compliancetender.domain.model.ComplianceRequirement;
import za.co.handyflow.platform.compliancetender.domain.repository.ComplianceRequirementRepository;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class TenderServiceTest {

    @Mock private AuditTrailFacade trail;
    @Mock private TenderRepository tenderRepository;
    @Mock private TenderRequirementRepository requirementRepository;
    @Mock private TenantNumberingFacade numberingFacade;
    @Mock private TenderSnapshotService snapshotService;
    @Mock private ComplianceRequirementRepository catalogueRepository;
    @Mock private TenderSubmissionGate submissionGate;

    private TenderService service() {
        return new TenderService(tenderRepository, requirementRepository, numberingFacade, snapshotService, catalogueRepository, submissionGate, new TenderAuditLog(trail));
    }

    private static final TenantId TENANT = TenantId.generate();
    private static final UUID USER = UUID.randomUUID();

    @Test
    @DisplayName("create() gets its tender number from TenantNumberingFacade, not hand-rolled")
    void create_usesNumberingFacade() {
        when(numberingFacade.next(TENANT, "TENDER", "TND")).thenReturn("ZETA-TND-00001");

        var req = new CreateTenderRequest("Municipal Road Upgrade", "City of Cape Town", "CCT-2026-045",
                null, null, null, null, "Construction", "cidb Grade 6GB");

        var response = service().create(TENANT, req, USER);

        assertThat(response.tenderNumber()).isEqualTo("ZETA-TND-00001");
        assertThat(response.status()).isEqualTo("DRAFT");
    }

    @Test
    @DisplayName("addRequirement() throws if the tender doesn't belong to this tenant")
    void addRequirement_unknownTender_throws() {
        UUID tenderId = UUID.randomUUID();
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.empty());

        var req = new CreateTenderRequirementRequest(null, "Valid CSD registration", "COMPLIANCE");

        assertThatThrownBy(() -> service().addRequirement(TENANT, tenderId, req, USER))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("transition() delegates to the entity's own transitionTo, surfacing its validation")
    void transition_delegatesToEntity() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = Tender.create(TENANT, "TND-00001", "Test Tender", null, null,
                null, null, null, null, null, null, USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));

        var req = new TransitionTenderRequest("SUBMITTED");

        // DRAFT -> SUBMITTED is not a valid jump; the entity's own rule should surface here unchanged
        assertThatThrownBy(() -> service().transition(TENANT, tenderId, req, USER))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("a successful transition to SUBMITTED automatically captures a snapshot")
    void transition_toSubmitted_capturesSnapshotAutomatically() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = Tender.create(TENANT, "TND-00001", "Test Tender", null, null,
                null, null, null, null, null, null, USER);
        tender.transitionTo("IN_PREPARATION", USER);
        tender.transitionTo("INTERNAL_REVIEW", USER);
        tender.transitionTo("READY_TO_SUBMIT", USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));

        service().transition(TENANT, tenderId, new TransitionTenderRequest("SUBMITTED"), USER);

        org.mockito.Mockito.verify(snapshotService).captureSnapshot(TENANT, tenderId, USER);
    }

    @Test
    @DisplayName("a transition that is NOT to SUBMITTED never triggers a snapshot")
    void transition_notToSubmitted_doesNotCaptureSnapshot() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = Tender.create(TENANT, "TND-00001", "Test Tender", null, null,
                null, null, null, null, null, null, USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));

        service().transition(TENANT, tenderId, new TransitionTenderRequest("IN_PREPARATION"), USER);

        org.mockito.Mockito.verifyNoInteractions(snapshotService);
    }

    private Tender readyTender(UUID tenderId) {
        Tender tender = Tender.create(TENANT, "TND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
        tender.transitionTo("IN_PREPARATION", USER);
        tender.transitionTo("INTERNAL_REVIEW", USER);
        tender.transitionTo("READY_TO_SUBMIT", USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));
        return tender;
    }

    @Test
    @DisplayName("submitting with open issues and no reason is refused as a conflict, and nothing changes or is snapshotted")
    void transition_toSubmitted_withIssuesAndNoReason_isBlocked() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = readyTender(tenderId);
        when(submissionGate.assess(TENANT, tender)).thenReturn(SubmissionGateRules.Assessment.overridable("1 requirement is marked Missing."));

        assertThatThrownBy(() -> service().transition(TENANT, tenderId, new TransitionTenderRequest("SUBMITTED"), USER))
                .isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class)
                .hasMessageContaining("1 requirement is marked Missing.");

        assertThat(tender.getStatus()).isEqualTo("READY_TO_SUBMIT");
        verifyNoInteractions(snapshotService);
    }

    @Test
    @DisplayName("a mandatory requirement that is not met blocks submission, and a written reason does not unlock it")
    void transition_toSubmitted_mandatoryBlocker_cannotBeOverridden() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = readyTender(tenderId);
        when(submissionGate.assess(TENANT, tender)).thenReturn(SubmissionGateRules.Assessment.blocked("1 mandatory requirement is marked Missing."));

        assertThatThrownBy(() -> service().transition(TENANT, tenderId, new TransitionTenderRequest("SUBMITTED", "The authority said it is fine by phone"), USER))
                .isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class)
                .hasMessageContaining("cannot be submitted").hasMessageContaining("cannot be overridden");

        assertThat(tender.getStatus()).isEqualTo("READY_TO_SUBMIT");
        verifyNoInteractions(snapshotService);
        verifyNoInteractions(trail);
    }

    @Test
    @DisplayName("a requirement is mandatory and not disqualifying unless said otherwise")
    void addRequirement_defaultsToMandatory() {
        UUID tenderId = existingTender();
        var response = service().addRequirement(TENANT, tenderId, new CreateTenderRequirementRequest(null, "Valid CSD registration", "MANUAL"), USER);
        assertThat(response.mandatory()).isTrue();
        assertThat(response.disqualifying()).isFalse();
    }

    @Test
    @DisplayName("a requirement can be added as optional, or as disqualifying")
    void addRequirement_withFlags() {
        UUID tenderId = existingTender();
        var optional = service().addRequirement(TENANT, tenderId, new CreateTenderRequirementRequest(null, "Nice-to-have reference letter", "MANUAL", false, false), USER);
        var dq = service().addRequirement(TENANT, tenderId, new CreateTenderRequirementRequest(null, "Valid tax clearance", "MANUAL", true, true), USER);
        assertThat(optional.mandatory()).isFalse();
        assertThat(dq.mandatory()).isTrue();
        assertThat(dq.disqualifying()).isTrue();
    }

    @Test
    @DisplayName("making a mandatory requirement optional needs a reason, which is audited with the before and after")
    void updateRequirementFlags_downgradeNeedsReasonAndIsAudited() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = Tender.create(TENANT, "TND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
        TenderRequirement r = TenderRequirement.create(TENANT, tenderId, null, "Reference letter", "MANUAL", USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));
        when(requirementRepository.findByIdForTenant(TENANT, r.getId())).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service().updateRequirementFlags(TENANT, r.getId(), new UpdateTenderRequirementFlagsRequest(false, false, "meh"), USER))
                .isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class);
        assertThat(r.isMandatory()).isTrue();
        verifyNoInteractions(trail);

        var response = service().updateRequirementFlags(TENANT, r.getId(), new UpdateTenderRequirementFlagsRequest(false, false, "Authority confirmed it is optional"), USER);

        assertThat(response.mandatory()).isFalse();
        verify(trail).record(TENANT, "TENDER_REQUIREMENT_FLAGS_CHANGED", "TENDER", r.getTenderId(),
                java.util.Map.of("requirementId", r.getId().toString(), "mandatory", true, "disqualifying", false),
                java.util.Map.of("requirementId", r.getId().toString(), "mandatory", false, "disqualifying", false, "reason", "Authority confirmed it is optional"));
    }

    @Test
    @DisplayName("tightening a requirement needs no reason")
    void updateRequirementFlags_tighteningNeedsNoReason() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = Tender.create(TENANT, "TND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
        TenderRequirement r = TenderRequirement.create(TENANT, tenderId, null, "Reference letter", "MANUAL", USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));
        when(requirementRepository.findByIdForTenant(TENANT, r.getId())).thenReturn(Optional.of(r));

        var response = service().updateRequirementFlags(TENANT, r.getId(), new UpdateTenderRequirementFlagsRequest(true, true, null), USER);
        assertThat(response.disqualifying()).isTrue();
    }

    @Test
    @DisplayName("flags cannot be changed once the tender has been submitted")
    void updateRequirementFlags_afterSubmission_refused() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = Tender.create(TENANT, "TND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
        tender.transitionTo("IN_PREPARATION", USER);
        tender.transitionTo("INTERNAL_REVIEW", USER);
        tender.transitionTo("READY_TO_SUBMIT", USER);
        tender.transitionTo("SUBMITTED", USER);
        TenderRequirement r = TenderRequirement.create(TENANT, tenderId, null, "Reference letter", "MANUAL", USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));
        when(requirementRepository.findByIdForTenant(TENANT, r.getId())).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service().updateRequirementFlags(TENANT, r.getId(), new UpdateTenderRequirementFlagsRequest(false, false, "Authority confirmed it is optional"), USER))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("a too-short reason does not unlock the submission")
    void transition_toSubmitted_withShortReason_isBlocked() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = readyTender(tenderId);
        when(submissionGate.assess(TENANT, tender)).thenReturn(SubmissionGateRules.Assessment.overridable("No submission package has been built for this tender."));

        assertThatThrownBy(() -> service().transition(TENANT, tenderId, new TransitionTenderRequest("SUBMITTED", "ok"), USER))
                .isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class);
        assertThat(tender.getStatus()).isEqualTo("READY_TO_SUBMIT");
    }

    @Test
    @DisplayName("submitting with open issues and a written reason goes ahead, and the reason is kept in the snapshot")
    void transition_toSubmitted_withReason_goesAheadAndKeepsReason() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = readyTender(tenderId);
        when(submissionGate.assess(TENANT, tender)).thenReturn(SubmissionGateRules.Assessment.overridable("1 requirement is marked Missing."));

        service().transition(TENANT, tenderId, new TransitionTenderRequest("SUBMITTED", "  Authority accepted the late letter by email  "), USER);

        assertThat(tender.getStatus()).isEqualTo("SUBMITTED");
        verify(snapshotService).captureSnapshot(TENANT, tenderId, USER, "Authority accepted the late letter by email");
    }

    @Test
    @DisplayName("a status change is written to the audit trail with the before and after, including any override reason")
    void transition_isAudited() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = readyTender(tenderId);
        when(submissionGate.assess(TENANT, tender)).thenReturn(SubmissionGateRules.Assessment.overridable("1 requirement is marked Missing."));

        service().transition(TENANT, tenderId, new TransitionTenderRequest("SUBMITTED", "Authority accepted the late letter"), USER);

        verify(trail).record(TENANT, "TENDER_STATUS_CHANGED", "TENDER", tenderId,
                java.util.Map.of("status", "READY_TO_SUBMIT"),
                java.util.Map.of("status", "SUBMITTED", "overrideReason", "Authority accepted the late letter"));
    }

    @Test
    @DisplayName("a refused transition leaves nothing in the audit trail")
    void transition_refused_isNotAudited() {
        UUID tenderId = existingTender();
        assertThatThrownBy(() -> service().transition(TENANT, tenderId, new TransitionTenderRequest("SUBMITTED"), USER))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(trail);
    }

    // ---- the requirement reference must be one of THIS tenant's own tracked requirements -------------------------------------

    private UUID existingTender() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = Tender.create(TENANT, "TND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));
        return tenderId;
    }

    @Test
    @DisplayName("addRequirement() attaches a requirement that is one of your own tracked requirements")
    void addRequirement_ownTrackedRequirement_isAttached() {
        UUID tenderId = existingTender(), trackedId = UUID.randomUUID();
        when(catalogueRepository.findByIdForTenant(TENANT, trackedId)).thenReturn(Optional.of(ComplianceRequirement.create(TENANT, "CSD_ACTIVE", "CSD", null, null, true, USER)));

        var response = service().addRequirement(TENANT, tenderId, new CreateTenderRequirementRequest(trackedId, "Valid CSD registration", "COMPLIANCE"), USER);

        assertThat(response.complianceRequirementId()).isEqualTo(trackedId);
    }

    @Test
    @DisplayName("addRequirement() refuses a tracked-requirement id that is not one of this tenant's (another tenant's, or unknown), and saves nothing")
    void addRequirement_notYourTrackedRequirement_isRefused() {
        UUID tenderId = existingTender(), foreignId = UUID.randomUUID();
        when(catalogueRepository.findByIdForTenant(TENANT, foreignId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().addRequirement(TENANT, tenderId, new CreateTenderRequirementRequest(foreignId, "Valid CSD registration", "COMPLIANCE"), USER))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not one of your tracked requirements");
        verify(requirementRepository, never()).save(any());
    }

    @Test
    @DisplayName("addRequirement() without a link does not look anything up in the catalogue")
    void addRequirement_withoutLink_doesNotTouchTheCatalogue() {
        UUID tenderId = existingTender();

        var response = service().addRequirement(TENANT, tenderId, new CreateTenderRequirementRequest(null, "Typed by hand", "MANUAL"), USER);

        assertThat(response.complianceRequirementId()).isNull();
        verifyNoInteractions(catalogueRepository);
    }

    // ---- correcting a tender and its requirement matrix ---------------------------------------------------------------------

    private Tender tenderWith(UUID tenderId, String... statusPath) {
        Tender tender = Tender.create(TENANT, "TND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
        for (String s : statusPath) tender.transitionTo(s, USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));
        return tender;
    }

    private static UpdateTenderRequest edit(String name) {
        return new UpdateTenderRequest(name, " SANRAL ", "", java.time.LocalDate.of(2026, 12, 21), null, null, null, "Construction", null, null);
    }

    @Test
    @DisplayName("update() corrects the details, trims text and turns blanks into nothing")
    void update_changesDetails() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = tenderWith(tenderId);

        var response = service().update(TENANT, tenderId, edit("  New name "), USER);

        assertThat(response.name()).isEqualTo("New name");
        assertThat(tender.getTenderAuthority()).isEqualTo("SANRAL");
        assertThat(tender.getAuthorityReferenceNumber()).isNull();
        assertThat(tender.getClosingDate()).isEqualTo(java.time.LocalDate.of(2026, 12, 21));
        assertThat(response.tenderNumber()).isEqualTo("TND-00001");
        assertThat(response.status()).isEqualTo("DRAFT");
    }

    @Test
    @DisplayName("update() records that the tender requires pricing, and leaves it alone when the request does not say")
    void update_requiresPricing() {
        UUID tenderId = UUID.randomUUID();
        Tender tender = tenderWith(tenderId);

        var on = new UpdateTenderRequest("T", null, null, null, null, null, null, null, null, true);
        assertThat(service().update(TENANT, tenderId, on, USER).requiresPricing()).isTrue();
        assertThat(service().update(TENANT, tenderId, edit("T"), USER).requiresPricing()).isTrue();
        var off = new UpdateTenderRequest("T", null, null, null, null, null, null, null, null, false);
        assertThat(service().update(TENANT, tenderId, off, USER).requiresPricing()).isFalse();
        assertThat(tender.isRequiresPricing()).isFalse();
    }

    @Test
    @DisplayName("update() is refused once the tender has a final outcome, and a blank name is refused")
    void update_refusedWhenClosedOrNameBlank() {
        UUID closed = UUID.randomUUID(), open = UUID.randomUUID();
        tenderWith(closed, "WITHDRAWN");
        tenderWith(open);

        assertThatThrownBy(() -> service().update(TENANT, closed, edit("x"), USER)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> service().update(TENANT, open, edit("  "), USER)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("addRequirement() refuses the same tracked requirement, or the same wording, twice")
    void addRequirement_duplicateRefused() {
        UUID tenderId = existingTender(), trackedId = UUID.randomUUID();
        when(catalogueRepository.findByIdForTenant(TENANT, trackedId)).thenReturn(Optional.of(ComplianceRequirement.create(TENANT, "CIPC_REG", "CIPC", null, null, true, USER)));
        when(requirementRepository.findByTender(TENANT, tenderId)).thenReturn(List.of(
                TenderRequirement.create(TENANT, tenderId, trackedId, "Company registered with CIPC", "COMPLIANCE", USER),
                TenderRequirement.create(TENANT, tenderId, null, "Attended briefing", "MANUAL", USER)));

        assertThatThrownBy(() -> service().addRequirement(TENANT, tenderId, new CreateTenderRequirementRequest(trackedId, "Company registered with CIPC", "COMPLIANCE"), USER))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("already on this tender");
        assertThatThrownBy(() -> service().addRequirement(TENANT, tenderId, new CreateTenderRequirementRequest(null, "  attended BRIEFING ", "MANUAL"), USER))
                .isInstanceOf(IllegalStateException.class);
        verify(requirementRepository, never()).save(any());
    }

    @Test
    @DisplayName("removeRequirement() deletes while preparing and is refused after submission")
    void removeRequirement_onlyWhilePreparing() {
        UUID preparing = UUID.randomUUID(), submitted = UUID.randomUUID();
        tenderWith(preparing, "IN_PREPARATION");
        tenderWith(submitted, "IN_PREPARATION", "INTERNAL_REVIEW", "READY_TO_SUBMIT", "SUBMITTED");
        TenderRequirement a = TenderRequirement.create(TENANT, preparing, null, "A", "MANUAL", USER);
        TenderRequirement b = TenderRequirement.create(TENANT, submitted, null, "B", "MANUAL", USER);
        when(requirementRepository.findByIdForTenant(TENANT, a.getId())).thenReturn(Optional.of(a));
        when(requirementRepository.findByIdForTenant(TENANT, b.getId())).thenReturn(Optional.of(b));

        service().removeRequirement(TENANT, a.getId());
        verify(requirementRepository).delete(a);

        assertThatThrownBy(() -> service().removeRequirement(TENANT, b.getId())).isInstanceOf(IllegalStateException.class);
        verify(requirementRepository, never()).delete(b);
    }

    @Test
    @DisplayName("renameRequirement() rewords a custom line, refuses a tracked one and a clash with another line")
    void renameRequirement_rules() {
        UUID tenderId = UUID.randomUUID();
        tenderWith(tenderId);
        TenderRequirement custom = TenderRequirement.create(TENANT, tenderId, null, "Old wording", "MANUAL", USER);
        TenderRequirement other = TenderRequirement.create(TENANT, tenderId, null, "Other line", "MANUAL", USER);
        TenderRequirement tracked = TenderRequirement.create(TENANT, tenderId, UUID.randomUUID(), "Tracked line", "COMPLIANCE", USER);
        when(requirementRepository.findByIdForTenant(TENANT, custom.getId())).thenReturn(Optional.of(custom));
        when(requirementRepository.findByIdForTenant(TENANT, tracked.getId())).thenReturn(Optional.of(tracked));
        when(requirementRepository.findByTender(TENANT, tenderId)).thenReturn(List.of(custom, other));

        assertThatThrownBy(() -> service().renameRequirement(TENANT, tracked.getId(), new UpdateTenderRequirementRequest("x"), USER))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("tracked requirements");
        assertThatThrownBy(() -> service().renameRequirement(TENANT, custom.getId(), new UpdateTenderRequirementRequest("other LINE"), USER))
                .isInstanceOf(IllegalStateException.class);

        var response = service().renameRequirement(TENANT, custom.getId(), new UpdateTenderRequirementRequest("  New wording "), USER);
        assertThat(response.description()).isEqualTo("New wording");
    }
}
