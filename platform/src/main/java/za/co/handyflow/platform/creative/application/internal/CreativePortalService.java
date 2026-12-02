package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.approvals.application.ApprovalFacade;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.creative.domain.model.*;
import za.co.handyflow.platform.creative.domain.repository.*;
import za.co.handyflow.platform.creative.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The client portal: one link per job, no login. Staff make, change, withdraw and replace the link. The client sees the job's progress, proofs, deliveries,
 * quote total and invoice status, and, only if switched on, can approve a proof or ask for changes. Everything the client does is looked up through the
 * link's own job, so another job cannot be reached by changing an id in the address.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreativePortalService {

    private final CreJobPortalRepository portalRepo;
    private final CreJobRepository jobRepo;
    private final CreProofRepository proofRepo;
    private final CreProofCommentRepository commentRepo;
    private final CreMilestoneRepository milestoneRepo;
    private final CreTaskRepository taskRepo;
    private final CreRevisionRepository revisionRepo;
    private final CreDeliveryPackageRepository packageRepo;
    private final CreDeliveryItemRepository itemRepo;
    private final CreativeService creativeService;
    private final ApprovalFacade approvalFacade;
    private final InvoicingFacade invoicing;
    private final AuditTrailFacade auditTrail;
    private final JdbcTemplate jdbc;

    @Value("${app.frontend.url:https://app.handyflow.co.za}")
    private String frontendUrl;

    // ── staff ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public PortalResponse current(TenantId tenantId, UUID jobId) {
        findJob(tenantId, jobId);
        return portalRepo.findByJobIdAndRevokedAtIsNull(jobId).map(this::toResponse).orElse(null);
    }

    /** Makes a new link for the job. A link that already works is withdrawn first, so the old address stops at once. */
    @Transactional
    public PortalResponse create(TenantId tenantId, UUID jobId, PortalSettingsRequest req, UUID userId) {
        findJob(tenantId, jobId);
        Integer days = CrePortalRules.days(req == null ? null : req.days());
        if (days == null) throw badDays();
        var existing = portalRepo.findByJobIdAndRevokedAtIsNull(jobId);
        existing.ifPresent(p -> { p.revoke(); portalRepo.saveAndFlush(p); });
        CreJobPortal p = portalRepo.save(CreJobPortal.create(tenantId, jobId, CreDeliveryRules.newToken(), CreDeliveryRules.expiry(Instant.now(), days),
                req != null && Boolean.TRUE.equals(req.allowActions()), req != null && Boolean.TRUE.equals(req.showComments()), userId));
        auditTrail.record(tenantId, existing.isPresent() ? "CREATIVE_PORTAL_REGENERATED" : "CREATIVE_PORTAL_CREATED", "CREATIVE_JOB", jobId, null,
                Map.of("days", String.valueOf(days), "actions", String.valueOf(p.isAllowActions()), "comments", String.valueOf(p.isShowComments())));
        return toResponse(p);
    }

    @Transactional
    public PortalResponse update(TenantId tenantId, UUID jobId, PortalSettingsRequest req) {
        findJob(tenantId, jobId);
        CreJobPortal p = portalRepo.findByJobIdAndRevokedAtIsNull(jobId).orElseThrow(() -> new ResourceNotFoundException("Client link", jobId.toString()));
        Instant expiry = null;
        if (req.days() != null) {
            Integer days = CrePortalRules.days(req.days());
            if (days == null) throw badDays();
            expiry = CreDeliveryRules.expiry(Instant.now(), days);
        }
        p.update(req.allowActions() != null ? req.allowActions() : p.isAllowActions(), req.showComments() != null ? req.showComments() : p.isShowComments(), expiry);
        portalRepo.save(p);
        auditTrail.record(tenantId, "CREATIVE_PORTAL_UPDATED", "CREATIVE_JOB", jobId, null,
                Map.of("actions", String.valueOf(p.isAllowActions()), "comments", String.valueOf(p.isShowComments()), "expiresAt", p.getExpiresAt().toString()));
        return toResponse(p);
    }

    @Transactional
    public void revoke(TenantId tenantId, UUID jobId) {
        findJob(tenantId, jobId);
        portalRepo.findByJobIdAndRevokedAtIsNull(jobId).ifPresent(p -> {
            p.revoke();
            portalRepo.save(p);
            auditTrail.record(tenantId, "CREATIVE_PORTAL_REVOKED", "CREATIVE_JOB", jobId, null, Map.of());
        });
    }

    // ── the client ──────────────────────────────────────────────────────────

    @Transactional
    public PublicPortalResponse view(String token) {
        CreJobPortal portal = usable(token);
        CreJob job = jobFor(portal);
        portal.recordView();
        portalRepo.save(portal);
        audit(portal, "CREATIVE_PORTAL_VIEWED", Map.of());

        String company = tenantName(portal.getTenantId());
        List<CreMilestone> milestones = milestoneRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(job.getId());
        List<CreTask> tasks = taskRepo.findByJobIdOrderBySortOrderAscCreatedAtAsc(job.getId());
        int done = (int) tasks.stream().filter(CreTask::isDone).count();
        int used = revisionRepo.findByJobIdOrderByRoundNumberAsc(job.getId()).size();

        List<PublicPortalResponse.Proof> proofs = new ArrayList<>();
        List<PublicPortalResponse.Comment> comments = new ArrayList<>();
        for (CreProof p : proofRepo.findByJobIdOrderByVersionNumberDesc(job.getId())) {
            proofs.add(new PublicPortalResponse.Proof(p.getId(), p.getVersionNumber(), p.getTitle(), p.getFileName(),
                    p.getFileName() == null ? null : CreativeFileRules.safeContentType(p.getFileName()), p.getStatus(), p.getCreatedAt(),
                    portal.isAllowActions() && p.isPending() && actionableToken(portal.getTenantId(), p.getId()) != null));
            if (portal.isShowComments()) {
                commentRepo.findByProofIdOrderByCreatedAtAsc(p.getId()).forEach(c -> comments.add(new PublicPortalResponse.Comment(p.getVersionNumber(),
                        CrePortalRules.commentAuthor(c.getAuthorType(), c.getAuthorName(), company), "TEAM".equals(c.getAuthorType()), c.getComment(), c.getCreatedAt())));
            }
        }

        Instant now = Instant.now();
        List<PublicPortalResponse.Delivery> deliveries = new ArrayList<>();
        for (CreDeliveryPackage d : packageRepo.findByJobIdOrderByCreatedAtDesc(job.getId())) {
            if (!"ACTIVE".equals(CreDeliveryRules.state(d.getExpiresAt(), d.getRevokedAt(), now))) continue;
            deliveries.add(new PublicPortalResponse.Delivery(d.getTitle(), d.getExpiresAt(), base() + "/creative/delivery/" + d.getToken(),
                    itemRepo.findByPackageIdOrderBySortOrderAsc(d.getId()).stream().map(i -> new PublicPortalResponse.File(i.getFileName(), i.getFileSize())).toList()));
        }

        return new PublicPortalResponse(company, CrePortalRules.reference(job.getId()), job.getTitle(), job.getClientName(), job.getStatus(), job.getDueDate(),
                CrePlanRules.progressPercent(done, tasks.size()),
                milestones.stream().map(m -> new PublicPortalResponse.Milestone(m.getTitle(), m.getDueDate(), m.getStatus())).toList(),
                new PublicPortalResponse.Revisions(job.getIncludedRevisions(), used, CreScopeRules.remaining(job.getIncludedRevisions(), used)),
                proofs, deliveries, quote(portal, job), invoice(portal, job), portal.isAllowActions(), comments, portal.getExpiresAt());
    }

    /** A proof's file for the client, only if the proof belongs to the link's own job. */
    @Transactional
    public CreativeService.ProofFile proofFile(String token, UUID proofId) {
        CreJobPortal portal = usable(token);
        CreJob job = jobFor(portal);
        CreProof proof = proofOf(job, proofId);
        CreativeService.ProofFile file = creativeService.getProofFile(portal.getTenantId(), job.getId(), proof.getId());
        audit(portal, "CREATIVE_PORTAL_PROOF_VIEWED", Map.of("proof", proofId.toString(), "version", String.valueOf(proof.getVersionNumber())));
        return file;
    }

    @Transactional
    public void approve(String token, UUID proofId, PortalActionRequest req, String clientIp) {
        CreJobPortal portal = usable(token);
        if (req == null || req.clientName() == null || req.clientName().isBlank()) {
            throw new HandyFlowException("Please type your name to approve.", HttpStatus.BAD_REQUEST, "CREATIVE_PORTAL_NAME");
        }
        String stepToken = actionToken(portal, proofId);
        creativeService.approveProofByToken(stepToken, new ApproveProofRequest(req.clientName().trim(), req.clientEmail()), clientIp);
        audit(portal, "CREATIVE_PORTAL_PROOF_APPROVED", Map.of("proof", proofId.toString(), "by", req.clientName().trim()));
    }

    @Transactional
    public void requestChanges(String token, UUID proofId, PortalActionRequest req) {
        CreJobPortal portal = usable(token);
        if (req == null || req.reason() == null || req.reason().isBlank()) {
            throw new HandyFlowException("Please say what you would like changed.", HttpStatus.BAD_REQUEST, "CREATIVE_PORTAL_REASON");
        }
        String stepToken = actionToken(portal, proofId);
        creativeService.rejectProofByToken(stepToken, new RejectProofRequest(req.reason().trim()));
        audit(portal, "CREATIVE_PORTAL_CHANGES_REQUESTED", Map.of("proof", proofId.toString()));
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    /** The approval token to act with, after checking the link allows actions and the proof is the link's job's and waiting on one person. */
    private String actionToken(CreJobPortal portal, UUID proofId) {
        if (!portal.isAllowActions()) {
            throw new HandyFlowException("Approving from this page is not switched on. Please use the approval link we emailed you.", HttpStatus.FORBIDDEN, "CREATIVE_PORTAL_ACTIONS_OFF");
        }
        CreJob job = jobFor(portal);
        CreProof proof = proofOf(job, proofId);
        String token = proof.isPending() ? actionableToken(portal.getTenantId(), proof.getId()) : null;
        if (token == null) {
            throw new HandyFlowException("This proof is not waiting for your answer here. If it needs several people to approve, please use the link we emailed you.",
                    HttpStatus.CONFLICT, "CREATIVE_PORTAL_NOT_ACTIONABLE");
        }
        return token;
    }

    private String actionableToken(TenantId tenantId, UUID proofId) {
        return approvalFacade.getLatestRequestForEntity(tenantId, "creative", "PROOF", proofId).map(r -> CrePortalRules.actionableToken(r.status(),
                r.steps().stream().map(s -> new CrePortalRules.Step(s.status(), s.publicToken())).toList())).orElse(null);
    }

    private PublicPortalResponse.Quote quote(CreJobPortal portal, CreJob job) {
        if (job.getQuoteId() == null) return null;
        try {
            var q = creativeService.getQuote(portal.getTenantId(), job.getId());
            if (q.isEmpty() || q.get().status() == null || "DRAFT".equals(q.get().status())) return null;
            String url = invoicing.findQuotePublicToken(portal.getTenantId(), job.getQuoteId()).map(t -> base() + "/q/" + t).orElse(null);
            return new PublicPortalResponse.Quote(q.get().quoteNumber(), q.get().status(), q.get().total(), url);
        } catch (RuntimeException e) {
            log.warn("Portal could not read the quote of job={}: {}", job.getId(), e.getMessage());
            return null;
        }
    }

    private PublicPortalResponse.Invoice invoice(CreJobPortal portal, CreJob job) {
        if (job.getInvoiceId() == null) return null;
        try {
            return invoicing.findInvoiceSummaries(portal.getTenantId(), List.of(job.getInvoiceId())).stream()
                    .filter(i -> !"DRAFT".equals(i.status())) // a draft is internal until it is issued
                    .findFirst().map(i -> new PublicPortalResponse.Invoice(i.invoiceNumber(), i.status(), i.total())).orElse(null);
        } catch (RuntimeException e) {
            log.warn("Portal could not read the invoice of job={}: {}", job.getId(), e.getMessage());
            return null;
        }
    }

    /** The link for this token if it still works. An unknown or wrongly sized token is a plain 404; a spent link says why. */
    private CreJobPortal usable(String token) {
        CreJobPortal p = token == null || token.length() != 64 ? null : portalRepo.findByToken(token).orElse(null);
        if (p == null) throw new ResourceNotFoundException("Project page", "link");
        String state = CreDeliveryRules.state(p.getExpiresAt(), p.getRevokedAt(), Instant.now());
        if ("REVOKED".equals(state)) throw new HandyFlowException("This link has been withdrawn. Please ask for a new one.", HttpStatus.GONE, "CREATIVE_PORTAL_REVOKED");
        if ("EXPIRED".equals(state)) throw new HandyFlowException("This link has expired. Please ask for a new one.", HttpStatus.GONE, "CREATIVE_PORTAL_EXPIRED");
        return p;
    }

    private CreJob jobFor(CreJobPortal portal) {
        return jobRepo.findByIdAndTenantId(portal.getJobId(), portal.getTenantId()).filter(j -> j.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Project page", "link"));
    }

    private CreProof proofOf(CreJob job, UUID proofId) {
        return proofRepo.findById(proofId).filter(p -> job.getId().equals(p.getJobId()))
                .orElseThrow(() -> new ResourceNotFoundException("Proof", proofId.toString()));
    }

    private CreJob findJob(TenantId tenantId, UUID jobId) {
        return jobRepo.findByIdAndTenantId(jobId, tenantId).filter(j -> j.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId.toString()));
    }

    private PortalResponse toResponse(CreJobPortal p) {
        return new PortalResponse(p.getId(), CreDeliveryRules.state(p.getExpiresAt(), p.getRevokedAt(), Instant.now()), base() + "/creative/portal/" + p.getToken(),
                p.getExpiresAt(), p.getRevokedAt(), p.isAllowActions(), p.isShowComments(), p.getViewCount(), p.getLastViewedAt(), p.getCreatedAt());
    }

    /** Recording what the client did must never stop them seeing their project, so a failure to audit is logged, not thrown. */
    private void audit(CreJobPortal p, String action, Map<String, ?> after) {
        try {
            auditTrail.record(p.getTenantId(), action, "CREATIVE_JOB", p.getJobId(), null, after);
        } catch (RuntimeException e) {
            log.warn("Portal action {} was not audited for job={}: {}", action, p.getJobId(), e.getMessage());
        }
    }

    private String tenantName(TenantId tenantId) {
        try {
            return jdbc.queryForObject("SELECT name FROM tenants WHERE id = ?", String.class, tenantId.getValue());
        } catch (Exception e) { return "Your studio"; }
    }

    private String base() {
        return frontendUrl == null || frontendUrl.isBlank() ? "https://app.handyflow.co.za" : frontendUrl.trim().replaceAll("/+$", "");
    }

    private static HandyFlowException badDays() {
        return new HandyFlowException("A link can last from " + CrePortalRules.MIN_DAYS + " to " + CrePortalRules.MAX_DAYS + " days.", HttpStatus.BAD_REQUEST, "CREATIVE_PORTAL_DAYS");
    }
}
