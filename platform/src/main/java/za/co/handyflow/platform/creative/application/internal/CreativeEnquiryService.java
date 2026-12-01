package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreEnquiry;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.repository.CreEnquiryRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.dto.EnquiryRequest;
import za.co.handyflow.platform.creative.dto.EnquiryResponse;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Map;
import java.util.UUID;

/** Enquiries: a prospective piece of work, before it is a job. Converting one creates the job and carries the customer, contact and message across. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreativeEnquiryService {

    private final CreEnquiryRepository enquiryRepo;
    private final CreJobRepository jobRepo;
    private final AuditTrailFacade auditTrail;

    /** Field-injected so a test can leave it out; present in the running application. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private CrmFacade crm;

    @Transactional(readOnly = true)
    public Page<EnquiryResponse> list(TenantId tenantId, String status, Pageable pageable) {
        return enquiryRepo.findAll(tenantId, status, pageable).map(CreativeEnquiryService::toResponse);
    }

    @Transactional(readOnly = true)
    public EnquiryResponse get(TenantId tenantId, UUID id) {
        return toResponse(find(tenantId, id));
    }

    @Transactional
    public EnquiryResponse create(TenantId tenantId, UUID createdBy, EnquiryRequest req) {
        checkInput(tenantId, req);
        CreEnquiry e = CreEnquiry.create(tenantId, req.customerId(), req.contactName().trim(), blankToNull(req.contactEmail()), blankToNull(req.contactPhone()),
                req.subject().trim(), req.jobType(), blankToNull(req.message()), blankToNull(req.source()), createdBy);
        enquiryRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_ENQUIRY_CREATED", "CREATIVE_ENQUIRY", e.getId(), null, Map.of("subject", e.getSubject()));
        return toResponse(e);
    }

    @Transactional
    public EnquiryResponse update(TenantId tenantId, UUID id, EnquiryRequest req) {
        CreEnquiry e = find(tenantId, id);
        if (!CreEnquiryRules.canEdit(e.getStatus())) throw conflict("Only a new enquiry can be edited.");
        checkInput(tenantId, req);
        e.updateDetails(req.customerId(), req.contactName().trim(), blankToNull(req.contactEmail()), blankToNull(req.contactPhone()),
                req.subject().trim(), req.jobType(), blankToNull(req.message()), blankToNull(req.source()));
        enquiryRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_ENQUIRY_UPDATED", "CREATIVE_ENQUIRY", id, null, null);
        return toResponse(e);
    }

    /** Creates the job from the enquiry. The job starts in BRIEFING with the enquiry's message as its description. */
    @Transactional
    public EnquiryResponse convert(TenantId tenantId, UUID id, UUID userId) {
        CreEnquiry e = find(tenantId, id);
        if (!CreEnquiryRules.canConvert(e.getStatus())) throw conflict("Only a new enquiry can be turned into a job.");
        CreJob job = CreJob.create(tenantId, e.getCustomerId(), e.getContactName(), e.getContactEmail(), e.getSubject(), e.getJobType(),
                e.getMessage(), null, null, null, null, null, null, null, userId);
        jobRepo.save(job);
        e.markConverted(job.getId());
        enquiryRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_ENQUIRY_CONVERTED", "CREATIVE_ENQUIRY", id, null, Map.of("jobId", job.getId().toString()));
        auditTrail.record(tenantId, "CREATIVE_JOB_CREATED", "CREATIVE_JOB", job.getId(), null, Map.of("title", job.getTitle(), "status", job.getStatus(), "enquiryId", id.toString()));
        return toResponse(e);
    }

    @Transactional
    public EnquiryResponse markLost(TenantId tenantId, UUID id, String reason) {
        CreEnquiry e = find(tenantId, id);
        if (!CreEnquiryRules.canMarkLost(e.getStatus())) throw conflict("Only a new enquiry can be marked lost.");
        e.markLost(reason.trim());
        enquiryRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_ENQUIRY_LOST", "CREATIVE_ENQUIRY", id, null, Map.of("reason", e.getLostReason()));
        return toResponse(e);
    }

    @Transactional
    public EnquiryResponse reopen(TenantId tenantId, UUID id) {
        CreEnquiry e = find(tenantId, id);
        if (!CreEnquiryRules.canReopen(e.getStatus())) throw conflict("Only a lost enquiry can be reopened.");
        e.reopen();
        enquiryRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_ENQUIRY_REOPENED", "CREATIVE_ENQUIRY", id, null, null);
        return toResponse(e);
    }

    private void checkInput(TenantId tenantId, EnquiryRequest req) {
        if (!CreEnquiryRules.validJobType(req.jobType())) {
            throw new HandyFlowException("Unknown job type: " + req.jobType(), HttpStatus.BAD_REQUEST, "CREATIVE_BAD_JOB_TYPE");
        }
        if (req.customerId() != null && crm != null && !crm.customerExists(tenantId, req.customerId())) {
            throw new HandyFlowException("That customer was not found.", HttpStatus.BAD_REQUEST, "CREATIVE_CUSTOMER_NOT_FOUND");
        }
    }

    private CreEnquiry find(TenantId tenantId, UUID id) {
        return enquiryRepo.findActive(id, tenantId).orElseThrow(() -> new ResourceNotFoundException("Enquiry", id.toString()));
    }

    private static HandyFlowException conflict(String message) {
        return new HandyFlowException(message, HttpStatus.CONFLICT, "CREATIVE_INVALID_TRANSITION");
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static EnquiryResponse toResponse(CreEnquiry e) {
        return new EnquiryResponse(e.getId(), e.getCustomerId(), e.getContactName(), e.getContactEmail(), e.getContactPhone(), e.getSubject(), e.getJobType(),
                e.getMessage(), e.getSource(), e.getStatus(), e.getLostReason(), e.getJobId(), e.getCreatedAt(), e.getUpdatedAt());
    }
}
