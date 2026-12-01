package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreRevision;
import za.co.handyflow.platform.creative.domain.model.CreScopeChange;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreRevisionRepository;
import za.co.handyflow.platform.creative.domain.repository.CreScopeChangeRepository;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Revision rounds against the quoted allowance, and scope-change requests that add to what a job earns. */
@Service
@RequiredArgsConstructor
public class CreativeScopeService {

    private final CreRevisionRepository revisionRepo;
    private final CreScopeChangeRepository scopeRepo;
    private final CreJobRepository jobRepo;
    private final AuditTrailFacade auditTrail;

    @Transactional(readOnly = true)
    public RevisionsResponse revisions(TenantId tenantId, UUID jobId) {
        CreJob job = findJob(tenantId, jobId);
        Integer included = job.getIncludedRevisions();
        List<CreRevision> rounds = revisionRepo.findByJobIdOrderByRoundNumberAsc(jobId);
        int used = rounds.size();
        return new RevisionsResponse(included, used, CreScopeRules.remaining(included, used), CreScopeRules.overAllowance(included, used),
                rounds.stream().map(r -> new RevisionsResponse.Round(r.getId(), r.getRoundNumber(), r.getReason(), r.getRequestedBy(), r.getCreatedAt(),
                        CreScopeRules.overAllowance(included, r.getRoundNumber()))).toList());
    }

    @Transactional(readOnly = true)
    public ScopeChangeResponse list(TenantId tenantId, UUID jobId) {
        return build(findJob(tenantId, jobId));
    }

    @Transactional
    public ScopeChangeResponse create(TenantId tenantId, UUID jobId, ScopeChangeRequest req, UUID userId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreScopeChange c = CreScopeChange.create(tenantId, jobId, req.title().trim(), blankToNull(req.description()), req.extraAmount(), req.extraHours(), userId);
        scopeRepo.save(c);
        auditTrail.record(tenantId, "CREATIVE_SCOPE_CHANGE_PROPOSED", "CREATIVE_JOB", jobId, null, Map.of("changeId", c.getId().toString(), "amount", c.getExtraAmount().toPlainString()));
        return build(job);
    }

    @Transactional
    public ScopeChangeResponse approve(TenantId tenantId, UUID jobId, UUID id, String note, UUID userId) {
        return decide(tenantId, jobId, id, "APPROVED", "CREATIVE_SCOPE_CHANGE_APPROVED", note, userId);
    }

    @Transactional
    public ScopeChangeResponse reject(TenantId tenantId, UUID jobId, UUID id, String note, UUID userId) {
        return decide(tenantId, jobId, id, "REJECTED", "CREATIVE_SCOPE_CHANGE_REJECTED", note, userId);
    }

    @Transactional
    public ScopeChangeResponse withdraw(TenantId tenantId, UUID jobId, UUID id, String note, UUID userId) {
        return decide(tenantId, jobId, id, "WITHDRAWN", "CREATIVE_SCOPE_CHANGE_WITHDRAWN", note, userId);
    }

    /** Total of approved scope changes, excluding VAT. Used by costing as part of revenue. */
    @Transactional(readOnly = true)
    public BigDecimal approvedAmount(UUID jobId) {
        return sum(scopeRepo.findByJobIdOrderByCreatedAtDesc(jobId), "APPROVED");
    }

    private ScopeChangeResponse decide(TenantId tenantId, UUID jobId, UUID id, String status, String action, String note, UUID userId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreScopeChange c = scopeRepo.findById(id).filter(x -> jobId.equals(x.getJobId())).orElseThrow(() -> new ResourceNotFoundException("Scope change", id.toString()));
        if (!CreScopeRules.decidable(c.getStatus())) {
            throw new HandyFlowException("A scope change that is " + c.getStatus().toLowerCase() + " cannot be changed again.", HttpStatus.CONFLICT, "CREATIVE_SCOPE_CHANGE_DECIDED");
        }
        c.decide(status, blankToNull(note), userId);
        scopeRepo.save(c);
        auditTrail.record(tenantId, action, "CREATIVE_JOB", jobId, Map.of("status", "PROPOSED"), Map.of("changeId", id.toString(), "status", status));
        return build(job);
    }

    private ScopeChangeResponse build(CreJob job) {
        List<CreScopeChange> all = scopeRepo.findByJobIdOrderByCreatedAtDesc(job.getId());
        return new ScopeChangeResponse(CreScopeRules.open(job.getStatus()), sum(all, "APPROVED"), sum(all, "PROPOSED"),
                all.stream().map(c -> new ScopeChangeResponse.Item(c.getId(), c.getTitle(), c.getDescription(), c.getExtraAmount(), c.getExtraHours(), c.getStatus(),
                        c.getDecisionNote(), c.getDecidedBy(), c.getDecidedAt(), c.getCreatedAt())).toList());
    }

    private static BigDecimal sum(List<CreScopeChange> all, String status) {
        return all.stream().filter(c -> status.equals(c.getStatus())).map(CreScopeChange::getExtraAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private CreJob findJob(TenantId tenantId, UUID jobId) {
        return jobRepo.findByIdAndTenantId(jobId, tenantId).filter(j -> j.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId.toString()));
    }

    private static CreJob requireOpen(CreJob job) {
        if (!CreScopeRules.open(job.getStatus())) {
            throw new HandyFlowException("Scope changes cannot be made on a " + job.getStatus().toLowerCase() + " job.", HttpStatus.CONFLICT, "CREATIVE_SCOPE_CLOSED");
        }
        return job;
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
