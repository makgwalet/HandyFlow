package za.co.handyflow.platform.compliancetender.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.compliancetender.domain.model.Tender;
import za.co.handyflow.platform.compliancetender.domain.model.TenderPackage;
import za.co.handyflow.platform.compliancetender.domain.model.TenderSubmission;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderPackageRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderRepository;
import za.co.handyflow.platform.compliancetender.domain.repository.TenderSubmissionRepository;
import za.co.handyflow.platform.compliancetender.dto.RecordTenderSubmissionRequest;
import za.co.handyflow.platform.compliancetender.dto.TenderSubmissionResponse;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.evidence.application.EvidenceFacade.DownloadedEvidence;
import za.co.handyflow.platform.evidence.dto.EvidenceResponse;
import za.co.handyflow.platform.shared.FileSignatureRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.UploadHead;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The record of how a tender was actually handed in and the proof it arrived (audit D8, V1024). Rules live in {@link SubmissionRecordRules}.
 * A record can only be made once the tender has been marked Submitted. The newest package at that moment is referenced by id and hash, not copied.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TenderSubmissionService {

    static final String RECEIPT_EVIDENCE_TYPE = "Tender submission receipt";
    static final String SOURCE_MODULE = "compliancetender";
    static final String RELATED_ENTITY = "TenderSubmission";

    private final TenderRepository tenderRepository;
    private final TenderPackageRepository packageRepository;
    private final TenderSubmissionRepository submissionRepository;
    private final EvidenceFacade evidenceFacade;
    private final TenderAuditLog audit;

    @Transactional(readOnly = true)
    public List<TenderSubmissionResponse> list(TenantId tenantId, UUID tenderId) {
        tender(tenantId, tenderId);
        return submissionRepository.findByTender(tenantId, tenderId).stream().map(TenderSubmissionService::toResponse).toList();
    }

    @Transactional
    public TenderSubmissionResponse record(TenantId tenantId, UUID tenderId, RecordTenderSubmissionRequest req, UUID userId, String userName) {
        Tender tender = tender(tenantId, tenderId);
        if (!tender.isSubmitted()) {
            throw new HandyFlowException("Mark the tender as Submitted first; then record how it was handed in.", HttpStatus.CONFLICT, "NOT_SUBMITTED");
        }
        Instant now = Instant.now();
        Instant when = req.submittedAt() == null ? now : req.submittedAt();
        String problem = SubmissionRecordRules.problemWithNewRecord(req.method(), req.destination(), when, now);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "SUBMISSION_INVALID");

        List<TenderSubmission> existing = submissionRepository.findByTender(tenantId, tenderId);
        if (!SubmissionRecordRules.mayRecordAnother(existing.stream().map(TenderSubmission::getStatus).toList())) {
            throw new HandyFlowException("This tender already has a confirmed receipt. A second submission would be a duplicate bid.", HttpStatus.CONFLICT, "ALREADY_CONFIRMED");
        }
        existing.forEach(TenderSubmission::supersede);

        TenderPackage newest = packageRepository.findByTender(tenantId, tenderId).stream().findFirst().orElse(null);
        TenderSubmission saved = submissionRepository.save(TenderSubmission.record(tenantId, tenderId,
                newest == null ? null : newest.getId(), newest == null ? null : newest.getVersionNo(), newest == null ? null : newest.getPackageHash(),
                req.method(), req.destination(), when, req.confirmationNumber(), userId, userName));
        audit.tender(tenantId, "TENDER_SUBMISSION_RECORDED", tenderId, null, TenderAuditLog.details("submissionId", saved.getId(), "method", saved.getMethod(), "destination", saved.getDestination(),
                "submittedAt", saved.getSubmittedAt(), "packageVersion", saved.getPackageVersionNo(), "packageHash", saved.getPackageHash()));
        log.info("Tender submission recorded id={} tender={} method={} package={} tenant={}", saved.getId(), tenderId, saved.getMethod(), saved.getPackageVersionNo(), tenantId);
        return toResponse(saved);
    }

    @Transactional
    public TenderSubmissionResponse confirmReceipt(TenantId tenantId, UUID submissionId, MultipartFile file, String confirmationNumber, UUID userId, String userName) {
        TenderSubmission s = find(tenantId, submissionId);
        if (!SubmissionRecordRules.awaitingProof(s.getStatus())) {
            throw new HandyFlowException("This submission is " + s.getStatus() + " and cannot be confirmed.", HttpStatus.CONFLICT, "SUBMISSION_STATE");
        }
        if (file == null) throw new HandyFlowException("Attach the receipt file.", HttpStatus.BAD_REQUEST, "RECEIPT_REQUIRED");
        String problem = SubmissionRecordRules.problemWithReceipt(file.getContentType(), file.getSize());
        if (problem == null) problem = FileSignatureRules.problem(file.getOriginalFilename(), UploadHead.of(file), FileSignatureRules.RECEIPT_TYPES);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "RECEIPT_INVALID");

        EvidenceResponse evidence = evidenceFacade.attach(tenantId, file, RECEIPT_EVIDENCE_TYPE, SOURCE_MODULE, RELATED_ENTITY, s.getId(), null, userId, userName);
        s.confirmReceipt(evidence.id(), confirmationNumber, userId);
        audit.tender(tenantId, "TENDER_RECEIPT_CONFIRMED", s.getTenderId(), null, TenderAuditLog.details("submissionId", s.getId(), "receiptEvidenceId", evidence.id(), "confirmationNumber", s.getConfirmationNumber()));
        log.info("Tender submission receipt confirmed id={} tender={} tenant={}", s.getId(), s.getTenderId(), tenantId);
        return toResponse(submissionRepository.save(s));
    }

    @Transactional
    public TenderSubmissionResponse markFailed(TenantId tenantId, UUID submissionId, String reason) {
        TenderSubmission s = find(tenantId, submissionId);
        if (!SubmissionRecordRules.hasFailureReason(reason)) {
            throw new HandyFlowException("Say what went wrong (at least " + SubmissionRecordRules.MIN_FAILURE_REASON + " characters).", HttpStatus.BAD_REQUEST, "FAILURE_REASON");
        }
        if (!SubmissionRecordRules.awaitingProof(s.getStatus())) {
            throw new HandyFlowException("This submission is " + s.getStatus() + " and cannot be marked as failed.", HttpStatus.CONFLICT, "SUBMISSION_STATE");
        }
        s.markFailed(reason);
        audit.tender(tenantId, "TENDER_SUBMISSION_FAILED", s.getTenderId(), null, TenderAuditLog.details("submissionId", s.getId(), "reason", s.getFailureReason()));
        log.warn("Tender submission marked failed id={} tender={} tenant={}", s.getId(), s.getTenderId(), tenantId);
        return toResponse(submissionRepository.save(s));
    }

    @Transactional(readOnly = true)
    public DownloadedEvidence downloadReceipt(TenantId tenantId, UUID submissionId) {
        TenderSubmission s = find(tenantId, submissionId);
        if (s.getReceiptEvidenceId() == null) throw new ResourceNotFoundException("Receipt", submissionId.toString());
        return evidenceFacade.downloadScoped(tenantId, SOURCE_MODULE, RELATED_ENTITY, s.getReceiptEvidenceId());
    }

    private Tender tender(TenantId tenantId, UUID tenderId) {
        return tenderRepository.findByIdForTenant(tenantId, tenderId).orElseThrow(() -> new ResourceNotFoundException("Tender", tenderId.toString()));
    }

    private TenderSubmission find(TenantId tenantId, UUID id) {
        return submissionRepository.findByIdForTenant(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("TenderSubmission", id.toString()));
    }

    static TenderSubmissionResponse toResponse(TenderSubmission s) {
        return new TenderSubmissionResponse(s.getId(), s.getTenderId(), s.getPackageId(), s.getPackageVersionNo(), s.getPackageHash(), s.getMethod(), s.getDestination(),
                s.getSubmittedAt(), s.getSubmittedByName(), s.getConfirmationNumber(), s.getStatus(), s.getReceiptEvidenceId() != null,
                s.getReceiptConfirmedAt(), s.getFailureReason());
    }
}
