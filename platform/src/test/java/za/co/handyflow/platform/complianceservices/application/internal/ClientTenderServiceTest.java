package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTender;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderRequirement;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceClient;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRequirementRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceClientRepository;
import za.co.handyflow.platform.complianceservices.dto.CreateClientTenderRequirementRequest;
import za.co.handyflow.platform.complianceservices.dto.UpdateClientTenderRequirementFlagsRequest;
import za.co.handyflow.platform.complianceservices.dto.CreateClientTenderRequest;
import za.co.handyflow.platform.complianceservices.dto.TransitionClientTenderRequest;
import za.co.handyflow.platform.identity.TenantNumberingFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import za.co.handyflow.platform.complianceservices.domain.model.ClientComplianceRequirement;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientComplianceRequirementRepository;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * Regression test for ClientTenderService — the numbering integration
 * (a CLIENT_TENDER/"CTND" documentType/code, distinct from
 * compliancetender's own "TND") and the client-scoping check that's new
 * relative to the tenant-scoped TenderService.
 */
@ExtendWith(MockitoExtension.class)
class ClientTenderServiceTest {

    @Mock private za.co.handyflow.platform.audittrail.application.AuditTrailFacade trail;
    @Mock private ClientTenderRepository tenderRepository;
    @Mock private ClientTenderRequirementRepository requirementRepository;
    @Mock private ComplianceClientRepository clientRepository;
    @Mock private TenantNumberingFacade numberingFacade;
    @Mock private ClientTenderSnapshotService snapshotService;
    @Mock private ClientComplianceRequirementRepository catalogueRepository;
    @Mock private ComplianceContactNotifier notifier;
    @Mock private ClientTenderApprovalService clientApprovals;

    private ClientTenderService service() {
        return new ClientTenderService(tenderRepository, requirementRepository, clientRepository, numberingFacade, snapshotService, catalogueRepository, new ClientTenderAuditLog(trail), clientApprovals, notifier);
    }

    private static final TenantId TENANT = TenantId.generate();
    private static final UUID USER = UUID.randomUUID();

    @Test
    @DisplayName("create() rejects a clientId that doesn't belong to this tenant")
    void create_unknownClient_rejects() {
        UUID clientId = UUID.randomUUID();
        when(clientRepository.findByIdForTenant(TENANT, clientId)).thenReturn(Optional.empty());

        var req = new CreateClientTenderRequest("Municipal Road Upgrade", "City of Cape Town", null,
                null, null, null, null, null, null);

        assertThatThrownBy(() -> service().create(TENANT, clientId, req, USER))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("create() gets its tender number from TenantNumberingFacade with CLIENT_TENDER/CTND, not TND")
    void create_usesCorrectNumberingCode() {
        UUID clientId = UUID.randomUUID();
        ComplianceClient client = ComplianceClient.create(TENANT, "Acme Construction", null, null, null, null, USER);
        when(clientRepository.findByIdForTenant(TENANT, clientId)).thenReturn(Optional.of(client));
        when(numberingFacade.next(TENANT, "CLIENT_TENDER", "CTND")).thenReturn("ZETA-CTND-00001");

        var req = new CreateClientTenderRequest("Municipal Road Upgrade", "City of Cape Town", null,
                null, null, null, null, null, null);
        var response = service().create(TENANT, clientId, req, USER);

        assertThat(response.tenderNumber()).isEqualTo("ZETA-CTND-00001");
        assertThat(response.clientId()).isEqualTo(clientId);
        assertThat(response.status()).isEqualTo("DRAFT");
    }

    @Test
    @DisplayName("transition() delegates to the entity's own transitionTo, surfacing its validation unchanged")
    void transition_delegatesToEntity() {
        UUID tenderId = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();
        ClientTender tender = ClientTender.create(TENANT, clientId, "CTND-00001", "Test Tender", null, null,
                null, null, null, null, null, null, USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));

        var req = new TransitionClientTenderRequest("SUBMITTED");

        assertThatThrownBy(() -> service().transition(TENANT, tenderId, req, USER))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("a successful transition to SUBMITTED automatically captures a snapshot")
    void transition_toSubmitted_capturesSnapshotAutomatically() {
        UUID tenderId = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();
        ClientTender tender = ClientTender.create(TENANT, clientId, "CTND-00001", "Test Tender", null, null,
                null, null, null, null, null, null, USER);
        tender.transitionTo("IN_PREPARATION", USER);
        tender.transitionTo("INTERNAL_REVIEW", USER);
        tender.transitionTo("READY_TO_SUBMIT", USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));

        service().transition(TENANT, tenderId, new TransitionClientTenderRequest("SUBMITTED"), USER);

        org.mockito.Mockito.verify(snapshotService).captureSnapshot(TENANT, tenderId, USER);
    }

    @Test
    @DisplayName("a transition that is NOT to SUBMITTED never triggers a snapshot")
    void transition_notToSubmitted_doesNotCaptureSnapshot() {
        UUID tenderId = UUID.randomUUID();
        UUID clientId = UUID.randomUUID();
        ClientTender tender = ClientTender.create(TENANT, clientId, "CTND-00001", "Test Tender", null, null,
                null, null, null, null, null, null, USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));

        service().transition(TENANT, tenderId, new TransitionClientTenderRequest("IN_PREPARATION"), USER);

        org.mockito.Mockito.verifyNoInteractions(snapshotService);
    }

    private ClientTender readyTender(UUID tenderId) {
        ClientTender tender = ClientTender.create(TENANT, UUID.randomUUID(), "CTND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
        tender.transitionTo("IN_PREPARATION", USER);
        tender.transitionTo("INTERNAL_REVIEW", USER);
        tender.transitionTo("READY_TO_SUBMIT", USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));
        return tender;
    }

    private void openRequirement(UUID tenderId, boolean mandatory, boolean disqualifying) {
        ClientTenderRequirement r = ClientTenderRequirement.create(TENANT, tenderId, null, "Tax clearance", "MANUAL", USER);
        r.setFlags(mandatory, disqualifying, USER);
        when(requirementRepository.findByTender(TENANT, tenderId)).thenReturn(List.of(r));
    }

    @Test
    @DisplayName("an open mandatory requirement blocks submission, a reason does not unlock it, and nothing is saved or snapshotted")
    void transition_toSubmitted_withOpenMandatoryRequirement_isBlockedEvenWithReason() {
        UUID tenderId = UUID.randomUUID();
        ClientTender tender = readyTender(tenderId);
        openRequirement(tenderId, true, false);

        assertThatThrownBy(() -> service().transition(TENANT, tenderId, new TransitionClientTenderRequest("SUBMITTED", "Client accepted the gap by email"), USER))
                .isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class).hasMessageContaining("cannot be submitted").hasMessageContaining("1 mandatory requirement");
        assertThat(tender.getStatus()).isEqualTo("READY_TO_SUBMIT");
        verifyNoInteractions(snapshotService);
        verifyNoInteractions(trail);
    }

    @Test
    @DisplayName("an unmet disqualifying requirement blocks submission and is named")
    void transition_toSubmitted_withOpenDisqualifyingRequirement_isBlocked() {
        UUID tenderId = UUID.randomUUID();
        readyTender(tenderId);
        openRequirement(tenderId, false, true);

        assertThatThrownBy(() -> service().transition(TENANT, tenderId, new TransitionClientTenderRequest("SUBMITTED"), USER))
                .isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class).hasMessageContaining("disqualifying").hasMessageContaining("Tax clearance");
        verifyNoInteractions(snapshotService);
    }

    @Test
    @DisplayName("an open optional requirement does not stop submission")
    void transition_toSubmitted_withOpenOptionalRequirement_goesAhead() {
        UUID tenderId = UUID.randomUUID();
        ClientTender tender = readyTender(tenderId);
        openRequirement(tenderId, false, false);

        service().transition(TENANT, tenderId, new TransitionClientTenderRequest("SUBMITTED"), USER);

        assertThat(tender.getStatus()).isEqualTo("SUBMITTED");
        verify(snapshotService).captureSnapshot(TENANT, tenderId, USER);
    }

    @Test
    @DisplayName("making a mandatory line optional without a reason is refused and nothing is saved")
    void updateRequirementFlags_downgradeWithoutReason_isRefused() {
        UUID reqId = UUID.randomUUID();
        ClientTenderRequirement r = ClientTenderRequirement.create(TENANT, UUID.randomUUID(), null, "Tax clearance", "MANUAL", USER);
        when(requirementRepository.findByIdForTenant(TENANT, reqId)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service().updateRequirementFlags(TENANT, reqId, new UpdateClientTenderRequirementFlagsRequest(false, false, "no"), USER))
                .isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class).hasMessageContaining("less strict");
        assertThat(r.isMandatory()).isTrue();
        verifyNoInteractions(trail);
    }

    @Test
    @DisplayName("with a reason the line is relaxed and the reason goes into the audit trail")
    void updateRequirementFlags_downgradeWithReason_isSavedAndAudited() {
        UUID reqId = UUID.randomUUID(), tenderId = UUID.randomUUID();
        ClientTenderRequirement r = ClientTenderRequirement.create(TENANT, tenderId, null, "Tax clearance", "MANUAL", USER);
        when(requirementRepository.findByIdForTenant(TENANT, reqId)).thenReturn(Optional.of(r));

        var response = service().updateRequirementFlags(TENANT, reqId, new UpdateClientTenderRequirementFlagsRequest(false, false, "  The client confirmed it is not required  "), USER);

        assertThat(response.mandatory()).isFalse();
        verify(trail).record(org.mockito.ArgumentMatchers.eq(TENANT), org.mockito.ArgumentMatchers.eq("CLIENT_TENDER_REQUIREMENT_FLAGS_CHANGED"), org.mockito.ArgumentMatchers.eq("CLIENT_TENDER"),
                org.mockito.ArgumentMatchers.eq(tenderId), org.mockito.ArgumentMatchers.anyMap(), org.mockito.ArgumentMatchers.argThat(m -> "The client confirmed it is not required".equals(m.get("reason"))));
    }

    private ClientTender preparingTender(UUID tenderId) {
        ClientTender tender = ClientTender.create(TENANT, UUID.randomUUID(), "CTND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
        tender.transitionTo("IN_PREPARATION", USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));
        return tender;
    }

    @Test
    @DisplayName("moving to internal review tells the client's authorised representative when approval is still owed")
    void transition_toInternalReview_notifiesWhenApprovalOwed() {
        UUID tenderId = UUID.randomUUID();
        ClientTender tender = preparingTender(tenderId);
        when(clientApprovals.blockers(TENANT, tender)).thenReturn(List.of("The client's authorised representative has not approved this tender yet."));

        service().transition(TENANT, tenderId, new TransitionClientTenderRequest("INTERNAL_REVIEW"), USER);

        verify(notifier).tenderAwaitingApproval(TENANT, tender);
    }

    @Test
    @DisplayName("nobody is told when the tender is already approved, or when it moves anywhere else")
    void transition_noNoticeWhenApprovedOrOtherStatus() {
        UUID tenderId = UUID.randomUUID();
        ClientTender tender = preparingTender(tenderId);

        service().transition(TENANT, tenderId, new TransitionClientTenderRequest("INTERNAL_REVIEW"), USER);      // blockers empty: already approved or not required
        service().transition(TENANT, tenderId, new TransitionClientTenderRequest("WITHDRAWN"), USER);

        org.mockito.Mockito.verifyNoInteractions(notifier);
    }

    // ---- the requirement reference must be one of THIS client's own tracked requirements -------------------------------------

    private UUID existingTender(UUID clientId) {
        UUID tenderId = UUID.randomUUID();
        ClientTender tender = ClientTender.create(TENANT, clientId, "CTND-00001", "Test Tender", null, null, null, null, null, null, null, null, USER);
        when(tenderRepository.findByIdForTenant(TENANT, tenderId)).thenReturn(Optional.of(tender));
        return tenderId;
    }

    @Test
    @DisplayName("addRequirement() attaches a requirement that is one of THIS client's own tracked requirements")
    void addRequirement_thisClientsRequirement_isAttached() {
        UUID clientId = UUID.randomUUID(), tenderId = existingTender(clientId), trackedId = UUID.randomUUID();
        when(catalogueRepository.findByIdForTenant(TENANT, trackedId)).thenReturn(Optional.of(ClientComplianceRequirement.create(TENANT, clientId, "CSD_ACTIVE", "CSD", null, null, true, USER)));

        var response = service().addRequirement(TENANT, tenderId, new CreateClientTenderRequirementRequest(trackedId, "Valid CSD registration", "COMPLIANCE"), USER);

        assertThat(response.clientRequirementId()).isEqualTo(trackedId);
    }

    @Test
    @DisplayName("addRequirement() refuses a tracked requirement that belongs to a DIFFERENT client of the same tenant, and saves nothing")
    void addRequirement_anotherClientsRequirement_isRefused() {
        UUID clientId = UUID.randomUUID(), otherClientId = UUID.randomUUID(), tenderId = existingTender(clientId), trackedId = UUID.randomUUID();
        when(catalogueRepository.findByIdForTenant(TENANT, trackedId)).thenReturn(Optional.of(ClientComplianceRequirement.create(TENANT, otherClientId, "CSD_ACTIVE", "CSD", null, null, true, USER)));

        assertThatThrownBy(() -> service().addRequirement(TENANT, tenderId, new CreateClientTenderRequirementRequest(trackedId, "Valid CSD registration", "COMPLIANCE"), USER))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("not one of this client's tracked requirements");
        verify(requirementRepository, never()).save(any());
    }

    @Test
    @DisplayName("addRequirement() refuses an unknown (or another tenant's) tracked-requirement id")
    void addRequirement_unknownRequirement_isRefused() {
        UUID clientId = UUID.randomUUID(), tenderId = existingTender(clientId), foreignId = UUID.randomUUID();
        when(catalogueRepository.findByIdForTenant(TENANT, foreignId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service().addRequirement(TENANT, tenderId, new CreateClientTenderRequirementRequest(foreignId, "x", "COMPLIANCE"), USER))
                .isInstanceOf(IllegalArgumentException.class);
        verify(requirementRepository, never()).save(any());
    }

    @Test
    @DisplayName("addRequirement() without a link does not look anything up in the catalogue")
    void addRequirement_withoutLink_doesNotTouchTheCatalogue() {
        UUID clientId = UUID.randomUUID(), tenderId = existingTender(clientId);

        var response = service().addRequirement(TENANT, tenderId, new CreateClientTenderRequirementRequest(null, "Typed by hand", "MANUAL"), USER);

        assertThat(response.clientRequirementId()).isNull();
        verifyNoInteractions(catalogueRepository);
    }
}
