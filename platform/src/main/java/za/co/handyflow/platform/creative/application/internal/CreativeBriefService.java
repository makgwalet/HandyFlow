package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreJobBrief;
import za.co.handyflow.platform.creative.domain.repository.CreJobBriefRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.dto.BriefRequest;
import za.co.handyflow.platform.creative.dto.BriefResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The structured brief of a job. A job without one reads as an empty brief, so the screen can show the form. */
@Service
@RequiredArgsConstructor
public class CreativeBriefService {

    private final CreJobBriefRepository briefRepo;
    private final CreJobRepository jobRepo;
    private final AuditTrailFacade auditTrail;

    @Transactional(readOnly = true)
    public BriefResponse get(TenantId tenantId, UUID jobId) {
        findJob(tenantId, jobId);
        return briefRepo.findById(jobId).map(CreativeBriefService::toResponse).orElseGet(() -> toResponse(CreJobBrief.forJob(jobId, tenantId)));
    }

    @Transactional
    public BriefResponse save(TenantId tenantId, UUID jobId, BriefRequest req, UUID userId) {
        findJob(tenantId, jobId);
        CreJobBrief brief = briefRepo.findById(jobId).orElseGet(() -> CreJobBrief.forJob(jobId, tenantId));
        brief.replace(CreBriefRules.clean(req.objectives()), CreBriefRules.clean(req.targetAudience()), CreBriefRules.clean(req.keyMessage()),
                CreBriefRules.clean(req.tone()), CreBriefRules.clean(req.deliverables()), CreBriefRules.clean(req.referenceNotes()),
                CreBriefRules.clean(req.constraints()), CreBriefRules.clean(req.approverName()), CreBriefRules.clean(req.approverEmail()), userId);
        briefRepo.save(brief);
        BriefResponse res = toResponse(brief);
        auditTrail.record(tenantId, "CREATIVE_BRIEF_SAVED", "CREATIVE_JOB", jobId, null, Map.of("complete", res.complete()));
        return res;
    }

    private CreJob findJob(TenantId tenantId, UUID jobId) {
        return jobRepo.findByIdAndTenantId(jobId, tenantId).filter(j -> j.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId.toString()));
    }

    private static BriefResponse toResponse(CreJobBrief b) {
        List<String> missing = CreBriefRules.missing(b.getObjectives(), b.getTargetAudience(), b.getDeliverables());
        return new BriefResponse(b.getJobId(), b.getObjectives(), b.getTargetAudience(), b.getKeyMessage(), b.getTone(), b.getDeliverables(),
                b.getReferenceNotes(), b.getConstraints(), b.getApproverName(), b.getApproverEmail(), missing.isEmpty(), missing, b.getUpdatedAt());
    }
}
