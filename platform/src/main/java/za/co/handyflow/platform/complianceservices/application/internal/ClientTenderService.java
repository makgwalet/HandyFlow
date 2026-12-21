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
    private final ComplianceContactNotifier notifier;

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
        if (submitting && "READY_TO_SUBMIT".equals(tender.getStatus())) {
            // the client's own sign-off cannot be overridden: it is the control, and an override would defeat it
            List<String> blockers = new java.util.ArrayList<>(clientApprovals.blockers(tenantId, tender));
            // a mandatory or disqualifying requirement that is not met cannot be talked past either
            blockers.addAll(ClientTenderGateRules.assess(requirementRepository.findByTender(tenantId, id).stream()
                    .map(r -> new ClientTenderGateRules.RequirementFacts(r.getDescription(), r.getStatus(), r.isMandatory(), r.isDisqualifying())).toList()).blockers());
            if (!blockers.isEmpty()) {
                throw new HandyFlowException("This tender cannot be submitted: " + String.join(" ", blockers) + " These must be settled first; they cannot be overridden.",
                        HttpStatus.CONFLICT, "SUBMISSION_BLOCKED");
            }
        }
        String from = tender.getStatus();
        tender.transitionTo(req.newStatus(), updatedBy);
        tenderRepository.save(tender);
        java.util.Map<String, Object> after = new java.util.LinkedHashMap<>(AuditDetails.of("status", req.newStatus()));
        if (submitting) after.putAll(clientApprovals.submittedRecord(tenantId, id));     // who at the client approved, when, and which version
        audit.record(tenantId, "CLIENT_TENDER_STATUS_CHANGED", id, AuditDetails.of("status", from), after);
        log.info("Client tender transitioned id={} newStatus={} tenant={}", id, req.newStatus(), tenantId);

        if (submitting) {
            snapshotService.captureSnapshot(tenantId, id, updatedBy);
        }
        // the client's approval is the next step once the tender reaches review: tell their authorised representative, unless it is already approved
        if (("INTERNAL_REVIEW".equals(req.newStatus()) || "READY_TO_SUBMIT".equals(req.newStatus())) && !clientApprovals.blockers(tenantId, tender).isEmpty()) {
            notifier.tenderAwaitingApproval(tenantId, tender);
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
        requirePreparing(tender);
        // the foreign key only proves the row exists: check it is a tracked requirement of THIS client (same tenant, same client) before attaching it
        if (req.clientRequirementId() != null) {
            catalogueRepository.findByIdForTenant(tenantId, req.clientRequirementId())
                    .filter(c -> tender.getClientId().equals(c.getClientId()))
                    .orElseThrow(() -> new IllegalArgumentException("That requirement is not one of this client's tracked requirements"));
        }
        ClientTenderRequirement requirement = ClientTenderRequirement.create(tenantId, clientTenderId,
                req.clientRequirementId(), req.description(), req.source(), createdBy);
        if (req.mandatory() != null || req.disqualifying() != null) {
            requirement.setFlags(req.mandatory() == null || req.mandatory(), req.disqualifying() != null && req.disqualifying(), createdBy);
        }
        requirementRepository.save(requirement);
        audit.record(tenantId, "CLIENT_TENDER_REQUIREMENT_ADDED", clientTenderId, null, AuditDetails.of("requirementId", requirement.getId(), "description", requirement.getDescription(),
                "mandatory", requirement.isMandatory(), "disqualifying", requirement.isDisqualifying()));
        return toResponse(requirement);
    }

    /** Make a line mandatory or optional, and say whether failing it disqualifies the bid. Relaxing a line needs a reason, and every change is audited. */
    @Transactional
    public ClientTenderRequirementResponse updateRequirementFlags(TenantId tenantId, UUID requirementId, UpdateClientTenderRequirementFlagsRequest req, UUID updatedBy) {
        ClientTenderRequirement requirement = requirementRepository.findByIdForTenant(tenantId, requirementId)
                .orElseThrow(() -> new ResourceNotFoundException("ClientTenderRequirement", requirementId.toString()));
        requirePreparing(find(tenantId, requirement.getClientTenderId()));
        String problem = ClientRequirementFlagRules.problem(requirement.isMandatory(), requirement.isDisqualifying(), req.mandatory(), req.disqualifying(), req.reason());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "REQUIREMENT_FLAGS");
        java.util.Map<String, Object> before = AuditDetails.of("requirementId", requirement.getId(), "mandatory", requirement.isMandatory(), "disqualifying", requirement.isDisqualifying());
        requirement.setFlags(req.mandatory(), req.disqualifying(), updatedBy);
        requirementRepository.save(requirement);
        audit.record(tenantId, "CLIENT_TENDER_REQUIREMENT_FLAGS_CHANGED", requirement.getClientTenderId(), before,
                AuditDetails.of("requirementId", requirement.getId(), "mandatory", requirement.isMandatory(), "disqualifying", requirement.isDisqualifying(),
                        "reason", req.reason() == null || req.reason().isBlank() ? null : req.reason().trim()));
        return toResponse(requirement);
    }

    @Transactional
    public ClientTenderRequirementResponse updateRequirementStatus(TenantId tenantId, UUID requirementId,
                                                                    UpdateClientTenderRequirementStatusRequest req, UUID updatedBy) {
        ClientTenderRequirement requirement = requirementRepository.findByIdForTenant(tenantId, requirementId)
                .orElseThrow(() -> new ResourceNotFoundException("ClientTenderRequirement", requirementId.toString()));
        requirePreparing(find(tenantId, requirement.getClientTenderId()));
        String newStatus = ClientRequirementStatusRules.normalise(req.status());
        if (newStatus == null) throw new HandyFlowException(ClientRequirementStatusRules.problem(req.status()), HttpStatus.BAD_REQUEST, "REQUIREMENT_STATUS");
        String was = requirement.getStatus();
        requirement.setStatus(newStatus, updatedBy);
        requirementRepository.save(requirement);
        audit.record(tenantId, "CLIENT_TENDER_REQUIREMENT_STATUS_CHANGED", requirement.getClientTenderId(), AuditDetails.of("requirementId", requirement.getId(), "status", was), AuditDetails.of("requirementId", requirement.getId(), "status", newStatus));
        return toResponse(requirement);
    }

    /** Once a tender is submitted, awarded, withdrawn or otherwise closed its requirement lines are a record and cannot be changed. */
    private void requirePreparing(ClientTender tender) {
        if (!tender.isPreparing())
            throw new HandyFlowException("This tender is no longer being prepared, so its requirements cannot be changed.", HttpStatus.CONFLICT, "TENDER_LOCKED");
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
                r.getDescription(), r.getSource(), r.getStatus(), r.isMandatory(), r.isDisqualifying());
    }
}
