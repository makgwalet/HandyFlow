package za.co.handyflow.platform.compliancetender.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.model.TenderRequirement;
import za.co.handyflow.platform.compliancetender.domain.repository.ComplianceRequirementRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRequirementRepository;
import za.co.handyflow.platform.compliancetender.dto.*;
import za.co.handyflow.platform.identity.TenantNumberingFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Phase 2 core tender service. Numbering uses TenantNumberingFacade the
 * same way every other document type migrated this session does — type
 * code "TND", document type "TENDER".
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenderService {

    private final TenderRepository tenderRepository;
    private final TenderRequirementRepository requirementRepository;
    private final TenantNumberingFacade numberingFacade;
    private final TenderSnapshotService snapshotService;
    private final ComplianceRequirementRepository catalogueRepository;
    private final TenderSubmissionGate submissionGate;
    private final TenderAuditLog audit;

    @Transactional(readOnly = true)
    public Page<TenderResponse> getTenders(TenantId tenantId, String status, Pageable pageable) {
        return tenderRepository.findAll(tenantId, status, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public TenderResponse getTender(TenantId tenantId, UUID id) {
        return toResponse(find(tenantId, id));
    }

    @Transactional
    public TenderResponse create(TenantId tenantId, CreateTenderRequest req, UUID createdBy) {
        String tenderNumber = numberingFacade.next(tenantId, "TENDER", "TND");
        Tender tender = Tender.create(tenantId, tenderNumber, req.name(), req.tenderAuthority(),
                req.authorityReferenceNumber(), req.closingDate(), req.briefingDate(), req.siteInspectionDate(),
                req.estimatedValue(), req.industry(), req.requiredClassOfWork(), createdBy);
        tenderRepository.save(tender);
        audit.tender(tenantId, "TENDER_CREATED", tender.getId(), null, TenderAuditLog.details("tenderNumber", tenderNumber, "name", tender.getName(), "closingDate", tender.getClosingDate()));
        log.info("Tender created id={} number={} tenant={}", tender.getId(), tenderNumber, tenantId);
        return toResponse(tender);
    }

    @Transactional
    public TenderResponse update(TenantId tenantId, UUID id, UpdateTenderRequest req, UUID updatedBy) {
        Tender tender = find(tenantId, id);
        Map<String, Object> before = detailsOf(tender);
        tender.updateDetails(req.name(), req.tenderAuthority(), req.authorityReferenceNumber(), req.closingDate(), req.briefingDate(),
                req.siteInspectionDate(), req.estimatedValue(), req.industry(), req.requiredClassOfWork(), updatedBy);
        if (req.requiresPricing() != null) tender.setRequiresPricing(req.requiresPricing(), updatedBy);
        tenderRepository.save(tender);
        audit.tender(tenantId, "TENDER_DETAILS_CHANGED", id, before, detailsOf(tender));
        log.info("Tender updated id={} tenant={}", id, tenantId);
        return toResponse(tender);
    }

    @Transactional
    public TenderResponse transition(TenantId tenantId, UUID id, TransitionTenderRequest req, UUID updatedBy) {
        Tender tender = find(tenantId, id);
        boolean submitting = "SUBMITTED".equals(req.newStatus());
        String override = null;
        if (submitting && "READY_TO_SUBMIT".equals(tender.getStatus())) {
            // the server decides, not the screen: open requirements and a missing, draft or out-of-date package stop the submission unless the person
            // says why they are going ahead. The reason is kept in the snapshot. Checked only from READY_TO_SUBMIT so an invalid jump still reports its own error.
            SubmissionGateRules.Assessment assessment = submissionGate.assess(tenantId, tender);
            if (!assessment.blockers().isEmpty()) {
                // a mandatory or disqualifying requirement that is not met cannot be talked past
                throw new HandyFlowException("This tender cannot be submitted: " + String.join(" ", assessment.blockers())
                        + " These must be settled first; they cannot be overridden.", HttpStatus.CONFLICT, "SUBMISSION_BLOCKED");
            }
            List<String> issues = assessment.overridable();
            if (!issues.isEmpty()) {
                if (!SubmissionGateRules.hasReason(req.overrideReason())) {
                    throw new HandyFlowException("This tender is not ready to submit: " + String.join(" ", issues)
                            + " To submit anyway, give a reason of at least " + SubmissionGateRules.MIN_REASON_LENGTH + " characters.",
                            HttpStatus.CONFLICT, "SUBMISSION_BLOCKED");
                }
                override = req.overrideReason().trim();
                log.warn("Tender submitted despite open issues id={} user={} reason={} issues={} tenant={}", id, updatedBy, override, issues, tenantId);
            }
        }
        String from = tender.getStatus();
        java.util.Map<String, Object> approved = submitting ? submissionGate.approvedRecord(tenantId, tender) : java.util.Map.of();
        tender.transitionTo(req.newStatus(), updatedBy);
        tenderRepository.save(tender);
        java.util.Map<String, Object> after = new java.util.LinkedHashMap<>(TenderAuditLog.details("status", req.newStatus(), "overrideReason", override));
        if (approved != null) after.putAll(approved);     // the approved package, its SHA-256 and the approvals it rests on, kept with the submission
        audit.tender(tenantId, "TENDER_STATUS_CHANGED", id, TenderAuditLog.details("status", from), after);
        log.info("Tender transitioned id={} newStatus={} tenant={}", id, req.newStatus(), tenantId);

        // A snapshot is captured automatically, not left as a separate step a
        // caller could forget — "submitted with no record of what was
        // submitted" would defeat the entire reason TenderSnapshotService
        // exists. See TenderSubmissionSnapshot's own Javadoc.
        if (submitting) {
            if (override == null) snapshotService.captureSnapshot(tenantId, id, updatedBy);
            else snapshotService.captureSnapshot(tenantId, id, updatedBy, override);
        }

        return toResponse(tender);
    }

    @Transactional
    public TenderResponse recordOutcome(TenantId tenantId, UUID id, RecordTenderOutcomeRequest req, UUID updatedBy) {
        Tender tender = find(tenantId, id);
        String from = tender.getStatus();
        tender.recordOutcome(req.outcome(), req.reason(), req.awardedValue(), updatedBy);
        tenderRepository.save(tender);
        audit.tender(tenantId, "TENDER_OUTCOME_RECORDED", id, TenderAuditLog.details("status", from), TenderAuditLog.details("status", req.outcome(), "reason", req.reason(), "awardedValue", req.awardedValue()));
        log.info("Tender outcome recorded id={} outcome={} tenant={}", id, req.outcome(), tenantId);
        return toResponse(tender);
    }

    // ── Requirement matrix ──────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<TenderRequirementResponse> getRequirements(TenantId tenantId, UUID tenderId) {
        find(tenantId, tenderId); // confirms the tender exists and belongs to this tenant
        return requirementRepository.findByTender(tenantId, tenderId).stream().map(this::toResponse).toList();
    }

    @Transactional
    public TenderRequirementResponse addRequirement(TenantId tenantId, UUID tenderId,
                                                     CreateTenderRequirementRequest req, UUID createdBy) {
        find(tenantId, tenderId);
        // the foreign key only proves the row exists, not that it is THIS tenant's: check it is one of your own tracked requirements before attaching it
        if (req.complianceRequirementId() != null) {
            catalogueRepository.findByIdForTenant(tenantId, req.complianceRequirementId())
                    .orElseThrow(() -> new IllegalArgumentException("That requirement is not one of your tracked requirements"));
        }
        for (TenderRequirement existing : requirementRepository.findByTender(tenantId, tenderId)) {
            boolean sameTracked = req.complianceRequirementId() != null && req.complianceRequirementId().equals(existing.getComplianceRequirementId());
            boolean sameText = existing.getDescription() != null && req.description() != null
                    && existing.getDescription().trim().equalsIgnoreCase(req.description().trim());
            if (sameTracked || sameText) throw new IllegalStateException("\"" + existing.getDescription() + "\" is already on this tender.");
        }
        TenderRequirement requirement = TenderRequirement.create(tenantId, tenderId, req.complianceRequirementId(),
                req.description(), req.source(), createdBy);
        if (req.mandatory() != null || req.disqualifying() != null) {
            requirement.setFlags(req.mandatory() == null || req.mandatory(), req.disqualifying() != null && req.disqualifying(), createdBy);
        }
        requirementRepository.save(requirement);
        audit.tender(tenantId, "TENDER_REQUIREMENT_ADDED", tenderId, null, TenderAuditLog.details("requirementId", requirement.getId(), "description", requirement.getDescription(), "mandatory", requirement.isMandatory(), "disqualifying", requirement.isDisqualifying()));
        return toResponse(requirement);
    }

    /** Make a line mandatory or optional, and say whether failing it disqualifies the bid. Relaxing a line needs a reason, and every change is audited. */
    @Transactional
    public TenderRequirementResponse updateRequirementFlags(TenantId tenantId, UUID requirementId, UpdateTenderRequirementFlagsRequest req, UUID updatedBy) {
        TenderRequirement requirement = requirementFor(tenantId, requirementId);
        String problem = RequirementFlagRules.problem(requirement.isMandatory(), requirement.isDisqualifying(), req.mandatory(), req.disqualifying(), req.reason());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "REQUIREMENT_FLAGS");
        Map<String, Object> before = TenderAuditLog.details("requirementId", requirement.getId(), "mandatory", requirement.isMandatory(), "disqualifying", requirement.isDisqualifying());
        requirement.setFlags(req.mandatory(), req.disqualifying(), updatedBy);
        requirementRepository.save(requirement);
        audit.tender(tenantId, "TENDER_REQUIREMENT_FLAGS_CHANGED", requirement.getTenderId(), before,
                TenderAuditLog.details("requirementId", requirement.getId(), "mandatory", requirement.isMandatory(), "disqualifying", requirement.isDisqualifying(),
                        "reason", req.reason() == null || req.reason().isBlank() ? null : req.reason().trim()));
        return toResponse(requirement);
    }

    @Transactional
    public TenderRequirementResponse updateRequirementStatus(TenantId tenantId, UUID requirementId,
                                                              UpdateTenderRequirementStatusRequest req, UUID updatedBy) {
        TenderRequirement requirement = requirementRepository.findByIdForTenant(tenantId, requirementId)
                .orElseThrow(() -> new ResourceNotFoundException("TenderRequirement", requirementId.toString()));
        String was = requirement.getStatus();
        requirement.setStatus(req.status(), updatedBy);
        requirementRepository.save(requirement);
        audit.tender(tenantId, "TENDER_REQUIREMENT_STATUS_CHANGED", requirement.getTenderId(), TenderAuditLog.details("requirementId", requirement.getId(), "status", was), TenderAuditLog.details("requirementId", requirement.getId(), "status", req.status()));
        return toResponse(requirement);
    }

    @Transactional
    public TenderRequirementResponse renameRequirement(TenantId tenantId, UUID requirementId, UpdateTenderRequirementRequest req, UUID updatedBy) {
        TenderRequirement requirement = requirementFor(tenantId, requirementId);
        if (requirement.getComplianceRequirementId() != null) {
            throw new IllegalStateException("This line comes from your tracked requirements. Change its wording under Requirements, or remove it and add a custom line.");
        }
        for (TenderRequirement other : requirementRepository.findByTender(tenantId, requirement.getTenderId())) {
            if (!other.getId().equals(requirement.getId()) && other.getDescription() != null
                    && other.getDescription().trim().equalsIgnoreCase(req.description().trim())) {
                throw new IllegalStateException("\"" + other.getDescription() + "\" is already on this tender.");
            }
        }
        String was = requirement.getDescription();
        requirement.rename(req.description(), updatedBy);
        requirementRepository.save(requirement);
        audit.tender(tenantId, "TENDER_REQUIREMENT_REWORDED", requirement.getTenderId(), TenderAuditLog.details("requirementId", requirement.getId(), "description", was), TenderAuditLog.details("requirementId", requirement.getId(), "description", requirement.getDescription()));
        return toResponse(requirement);
    }

    @Transactional
    public void removeRequirement(TenantId tenantId, UUID requirementId) {
        TenderRequirement requirement = requirementFor(tenantId, requirementId);
        requirementRepository.delete(requirement);
        audit.tender(tenantId, "TENDER_REQUIREMENT_REMOVED", requirement.getTenderId(), TenderAuditLog.details("requirementId", requirement.getId(), "description", requirement.getDescription(), "status", requirement.getStatus()), null);
        log.info("Tender requirement removed id={} tender={} tenant={}", requirementId, requirement.getTenderId(), tenantId);
    }

    /** The requirement, only if its tender is still being prepared: once submitted the matrix is the record of what was submitted. */
    private TenderRequirement requirementFor(TenantId tenantId, UUID requirementId) {
        TenderRequirement requirement = requirementRepository.findByIdForTenant(tenantId, requirementId)
                .orElseThrow(() -> new ResourceNotFoundException("TenderRequirement", requirementId.toString()));
        if (!find(tenantId, requirement.getTenderId()).isPreparing()) {
            throw new IllegalStateException("The requirement matrix can only be changed while the tender is being prepared.");
        }
        return requirement;
    }

    /** The details an auditor would want to compare before and after a change. */
    private static Map<String, Object> detailsOf(Tender t) {
        return TenderAuditLog.details("name", t.getName(), "tenderAuthority", t.getTenderAuthority(), "authorityReferenceNumber", t.getAuthorityReferenceNumber(),
                "closingDate", t.getClosingDate(), "briefingDate", t.getBriefingDate(), "siteInspectionDate", t.getSiteInspectionDate(),
                "estimatedValue", t.getEstimatedValue(), "industry", t.getIndustry(), "requiredClassOfWork", t.getRequiredClassOfWork(), "requiresPricing", t.isRequiresPricing());
    }

    private Tender find(TenantId tenantId, UUID id) {
        return tenderRepository.findByIdForTenant(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Tender", id.toString()));
    }

    private TenderResponse toResponse(Tender t) {
        return new TenderResponse(t.getId(), t.getTenderNumber(), t.getName(), t.getTenderAuthority(),
                t.getAuthorityReferenceNumber(), t.getClosingDate(), t.getBriefingDate(), t.getSiteInspectionDate(),
                t.getEstimatedValue(), t.getIndustry(), t.getRequiredClassOfWork(), t.getStatus(),
                t.getOutcomeReason(), t.getAwardedValue(), t.getSubmittedAt(), t.getCreatedAt(), t.isRequiresPricing());
    }

    private TenderRequirementResponse toResponse(TenderRequirement r) {
        return new TenderRequirementResponse(r.getId(), r.getTenderId(), r.getComplianceRequirementId(),
                r.getDescription(), r.getSource(), r.getStatus(), r.isMandatory(), r.isDisqualifying());
    }
}
