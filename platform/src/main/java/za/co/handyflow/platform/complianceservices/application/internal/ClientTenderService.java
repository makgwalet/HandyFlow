package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTender;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderRequirement;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientComplianceRequirementRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ClientTenderRequirementRepository;
import za.co.handyflow.platform.complianceservices.domain.repository.ComplianceClientRepository;
import za.co.handyflow.platform.complianceservices.dto.*;
import za.co.handyflow.platform.identity.TenantNumberingFacade;
import za.co.handyflow.platform.shared.AuditDetails;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Client-scoped counterpart to compliancetender.TenderService — same
 * lifecycle delegation, same numbering approach. Numbering uses
 * TenantNumberingFacade with documentType "CLIENT_TENDER" and default
 * code "CTND" — a distinct code from compliancetender's own tender
 * numbering ("TND"), since these are numbered independently per tenant
 * and mixing the two prefixes in one tenant's number sequence would be
 * confusing to whoever reads them later.
 * <p>
 * Snapshot capture on reaching SUBMITTED is now wired in, the same
 * "automatic, not a separate step a caller could forget" way
 * compliancetender.TenderService's own transition() calls
 * TenderSnapshotService.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClientTenderService {

    private final ClientTenderRepository tenderRepository;
    private final ClientTenderRequirementRepository requirementRepository;
    private final ComplianceClientRepository clientRepository;
    private final TenantNumberingFacade numberingFacade;
    private final ClientTenderSnapshotService snapshotService;
    private final ClientComplianceRequirementRepository catalogueRepository;
    private final ClientTenderAuditLog audit;
    private final ClientTenderApprovalService clientApprovals;

    @Transactional(readOnly = true)
    public Page<ClientTenderResponse> getTenders(TenantId tenantId, UUID clientId, String status, Pageable pageable) {
        requireClient(tenantId, clientId);
        return tenderRepository.findByClient(tenantId, clientId, status, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public ClientTenderResponse getTender(TenantId tenantId, UUID id) {
        return toResponse(find(tenantId, id));
    }

    @Transactional
    public ClientTenderResponse create(TenantId tenantId, UUID clientId, CreateClientTenderRequest req, UUID createdBy) {
        requireClient(tenantId, clientId);
        String tenderNumber = numberingFacade.next(tenantId, "CLIENT_TENDER", "CTND");
        ClientTender tender = ClientTender.create(tenantId, clientId, tenderNumber, req.name(), req.tenderAuthority(),
                req.authorityReferenceNumber(), req.closingDate(), req.briefingDate(), req.siteInspectionDate(),
                req.estimatedValue(), req.industry(), req.requiredClassOfWork(), createdBy);
        tenderRepository.save(tender);
        audit.record(tenantId, "CLIENT_TENDER_CREATED", tender.getId(), null, AuditDetails.of("tenderNumber", tenderNumber, "name", tender.getName(), "clientId", clientId, "closingDate", tender.getClosingDate()));
        log.info("Client tender created id={} number={} client={} tenant={}", tender.getId(), tenderNumber, clientId, tenantId);
        return toResponse(tender);
    }

    @Transactional
    public ClientTenderResponse transition(TenantId tenantId, UUID id, TransitionClientTenderRequest req, UUID updatedBy) {
        ClientTender tender = find(tenantId, id);
        boolean submitting = "SUBMITTED".equals(req.newStatus());
        String override = null;
        if (submitting && "READY_TO_SUBMIT".equals(tender.getStatus())) {
            // the client's own sign-off cannot be overridden: it is the control, and an override would defeat it
            List<String> approvalBlockers = clientApprovals.blockers(tenantId, tender);
            if (!approvalBlockers.isEmpty()) {
                throw new HandyFlowException("This tender cannot be submitted: " + String.join(" ", approvalBlockers) + " This cannot be overridden.",
                        HttpStatus.CONFLICT, "SUBMISSION_BLOCKED");
            }
            // the server decides, not the screen: open requirements stop the submission unless the person says why they are going ahead. Checked only from
            // READY_TO_SUBMIT so an invalid jump still reports its own error.
            List<String> issues = ClientTenderGateRules.issues(requirementRepository.findByTender(tenantId, id).stream().map(ClientTenderRequirement::getStatus).toList());
            if (!issues.isEmpty()) {
                if (!ClientTenderGateRules.hasReason(req.overrideReason())) {
                    throw new HandyFlowException("This tender is not ready to submit: " + String.join(" ", issues)
                            + " To submit anyway, give a reason of at least " + ClientTenderGateRules.MIN_REASON_LENGTH + " characters.",
                            HttpStatus.CONFLICT, "SUBMISSION_BLOCKED");
                }
                override = req.overrideReason().trim();
                log.warn("Client tender submitted despite open requirements id={} user={} reason={} issues={} tenant={}", id, updatedBy, override, issues, tenantId);
            }
        }
        String from = tender.getStatus();
        tender.transitionTo(req.newStatus(), updatedBy);
        tenderRepository.save(tender);
        java.util.Map<String, Object> after = new java.util.LinkedHashMap<>(AuditDetails.of("status", req.newStatus(), "overrideReason", override));
        if (submitting) after.putAll(clientApprovals.submittedRecord(tenantId, id));     // who at the client approved, when, and which version
        audit.record(tenantId, "CLIENT_TENDER_STATUS_CHANGED", id, AuditDetails.of("status", from), after);
        log.info("Client tender transitioned id={} newStatus={} tenant={}", id, req.newStatus(), tenantId);

        if (submitting) {
            if (override == null) snapshotService.captureSnapshot(tenantId, id, updatedBy);
            else snapshotService.captureSnapshot(tenantId, id, updatedBy, override);
        }

        return toResponse(tender);
    }

    @Transactional
    public ClientTenderResponse recordOutcome(TenantId tenantId, UUID id, RecordClientTenderOutcomeRequest req, UUID updatedBy) {
        ClientTender tender = find(tenantId, id);
        String from = tender.getStatus();
        tender.recordOutcome(req.outcome(), req.reason(), req.awardedValue(), updatedBy);
        tenderRepository.save(tender);
        audit.record(tenantId, "CLIENT_TENDER_OUTCOME_RECORDED", id, AuditDetails.of("status", from), AuditDetails.of("status", req.outcome(), "reason", req.reason(), "awardedValue", req.awardedValue()));
        log.info("Client tender outcome recorded id={} outcome={} tenant={}", id, req.outcome(), tenantId);
        return toResponse(tender);
    }

    @Transactional(readOnly = true)
    public List<ClientTenderRequirementResponse> getRequirements(TenantId tenantId, UUID clientTenderId) {
        find(tenantId, clientTenderId);
        return requirementRepository.findByTender(tenantId, clientTenderId).stream().map(this::toResponse).toList();
    }

    @Transactional
    public ClientTenderRequirementResponse addRequirement(TenantId tenantId, UUID clientTenderId,
                                                           CreateClientTenderRequirementRequest req, UUID createdBy) {
        ClientTender tender = find(tenantId, clientTenderId);
        // the foreign key only proves the row exists: check it is a tracked requirement of THIS client (same tenant, same client) before attaching it
        if (req.clientRequirementId() != null) {
            catalogueRepository.findByIdForTenant(tenantId, req.clientRequirementId())
                    .filter(c -> tender.getClientId().equals(c.getClientId()))
                    .orElseThrow(() -> new IllegalArgumentException("That requirement is not one of this client's tracked requirements"));
        }
        ClientTenderRequirement requirement = ClientTenderRequirement.create(tenantId, clientTenderId,
                req.clientRequirementId(), req.description(), req.source(), createdBy);
        requirementRepository.save(requirement);
        audit.record(tenantId, "CLIENT_TENDER_REQUIREMENT_ADDED", clientTenderId, null, AuditDetails.of("requirementId", requirement.getId(), "description", requirement.getDescription()));
        return toResponse(requirement);
    }

    @Transactional
    public ClientTenderRequirementResponse updateRequirementStatus(TenantId tenantId, UUID requirementId,
                                                                    UpdateClientTenderRequirementStatusRequest req, UUID updatedBy) {
        ClientTenderRequirement requirement = requirementRepository.findByIdForTenant(tenantId, requirementId)
                .orElseThrow(() -> new ResourceNotFoundException("ClientTenderRequirement", requirementId.toString()));
        String was = requirement.getStatus();
        requirement.setStatus(req.status(), updatedBy);
        requirementRepository.save(requirement);
        audit.record(tenantId, "CLIENT_TENDER_REQUIREMENT_STATUS_CHANGED", requirement.getClientTenderId(), AuditDetails.of("requirementId", requirement.getId(), "status", was), AuditDetails.of("requirementId", requirement.getId(), "status", req.status()));
        return toResponse(requirement);
    }

    private void requireClient(TenantId tenantId, UUID clientId) {
        if (clientRepository.findByIdForTenant(tenantId, clientId).isEmpty())
            throw new ResourceNotFoundException("ComplianceClient", clientId.toString());
    }

    private ClientTender find(TenantId tenantId, UUID id) {
        return tenderRepository.findByIdForTenant(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("ClientTender", id.toString()));
    }

    private ClientTenderResponse toResponse(ClientTender t) {
        return new ClientTenderResponse(t.getId(), t.getClientId(), t.getTenderNumber(), t.getName(), t.getTenderAuthority(),
                t.getAuthorityReferenceNumber(), t.getClosingDate(), t.getBriefingDate(), t.getSiteInspectionDate(),
                t.getEstimatedValue(), t.getIndustry(), t.getRequiredClassOfWork(), t.getStatus(),
                t.getOutcomeReason(), t.getAwardedValue(), t.getSubmittedAt(), t.getCreatedAt());
    }

    private ClientTenderRequirementResponse toResponse(ClientTenderRequirement r) {
        return new ClientTenderRequirementResponse(r.getId(), r.getClientTenderId(), r.getClientRequirementId(),
                r.getDescription(), r.getSource(), r.getStatus());
    }
}
