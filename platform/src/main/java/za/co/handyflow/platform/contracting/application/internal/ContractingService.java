package za.co.handyflow.platform.contracting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.HtmlUtils;
import za.co.handyflow.platform.contracting.domain.model.*;
import za.co.handyflow.platform.contracting.domain.repository.*;
import za.co.handyflow.platform.contracting.dto.*;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.documents.application.DocumentsFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.SmsService;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;

import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ContractingService {

    // ── Dependencies ──────────────────────────────────────────────────────────
    private final ContractRepository             contractRepo;
    private final ContractTemplateRepository     templateRepo;
    private final ContractPartyRepository        partyRepo;
    private final ContractSignatureRepository    signatureRepo;
    private final ContractCommentRepository      commentRepo;
    private final ContractSigningTokenRepository signingTokenRepo;
    private final ContractNumberGenerator        numberGen;
    private final ContractTemplateSeeder         templateSeeder;
    private final OtpService                     otpService;
    private final ContractPdfGenerator           pdfGenerator;
    private final ContractVariableResolver       variableResolver;
    private final SigningTokenService            signingTokenService;
    private final EmailService                   emailService;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ContractMailer mailer;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.identity.TenantFacade tenantFacade;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ContractConfidentiality confidentiality;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private ContractUsage usage;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private org.springframework.context.ApplicationEventPublisher events;

    /** Tells other modules what happened. A listener's failure never undoes the contract work. */
    private void emit(Contract c, za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.Type type, UUID partyId) {
        if (events == null) return;
        try {
            events.publishEvent(za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.of(
                    c.getTenantId(), c.getId(), c.getContractNumber(), type, partyId));
        } catch (RuntimeException e) {
            log.warn("Contract event {} for {} could not be published: {}", type, c.getContractNumber(), e.getMessage());
        }
    }

    private void meter(Contract c, String metric, long n) {
        if (usage != null) usage.record(TenantId.of(c.getTenantId()), metric, n);
    }
    private final za.co.handyflow.platform.notifications.application.TenantAdminRecipients staffRecipients;
    private final SmsService                     smsService;    // FIX: SMS now wired
    private final OtpRateLimitRepository          otpRateLimitRepo;
    private final PublicSigningRateLimiter        publicRateLimiter;
    private final ContractTemplateLegalReviewRepository templateReviewRepo;
    private final SigningPolicy                   signingPolicy;
    private final ContractApprovalService         approvals;
    private final ContractRedlineService         redline;      // body version history
    private final DocumentsFacade                documents;   // legal review evidence
    private final ContractRiskService            riskService;   // risk rules that block sending
    private final ContractNegotiationService     negotiationService; // counterparty negotiation: blocks sending while proposals wait
    private final ContractRecordsService         records;   // executed copy + records retention (V581)
    private final ContractWithdrawalRepository   withdrawalRepo;
    private final ContractAuthorityService       authority;       // delegated authority (enforced only when the organisation turns it on)   // immutable record of each withdrawn signing attempt

    @Value("${contracting.signing.base-url:http://localhost:5173}")
    private String baseUrl;

    // Staff notices (declines, amendment requests, executed and terminated copies) go to the people of the tenant that owns the
    // contract: the person who created it, or the tenant's administrators when that person cannot be reached. Never to one
    // platform-wide inbox (audit B1, a POPIA problem).

    // FIX: every smsService.send(...) call in this class used to run
    // synchronously, directly inside a @Transactional business method. That's
    // the same "notification failure poisons the business transaction"
    // problem already found and fixed once for TenantAdminRecipientsImpl —
    // if the SMS provider throws (timeout, invalid number, API error), that
    // exception propagates straight up and rolls back whatever real business
    // state was just about to commit (a party's decline, a signature, etc.).
    // This wrapper is the fix: it catches anything the provider throws and
    // returns false, so a flaky SMS gateway can never take down a legally
    // significant contract action with it. Every call site below now goes
    // through this instead of calling smsService.send(...) directly.
    /**
     * One contracting email, as the company (name, colour, logo; the company's signature when it goes to the other side). It leaves only
     * after the change it reports has committed, and not at all if that rolled back.
     */
    private void tell(Contract c, String to, String subject, za.co.handyflow.platform.shared.email.CustomerEmail.Content content,
                      boolean external, String filename, byte[] pdf) {
        tellCopy(c, to, subject, attached -> content, external, filename, new LazyBytes(() -> pdf));
    }

    /** Remembers what it fetched, so one notification round reads the stored signed copy once, not once per recipient. */
    private static final class LazyBytes {
        private final java.util.function.Supplier<byte[]> source;
        private boolean done;
        private byte[] value;
        LazyBytes(java.util.function.Supplier<byte[]> source) { this.source = source; }
        synchronized byte[] get() { if (!done) { value = source.get(); done = true; } return value; }
    }

    /** Like {@link #tell}, but the signed copy is fetched after the commit and the wording is told whether it is attached. */
    private void tellCopy(Contract c, String to, String subject,
                          java.util.function.Function<Boolean, za.co.handyflow.platform.shared.email.CustomerEmail.Content> contentFor,
                          boolean external, String filename, LazyBytes copy) {
        if (to == null || to.isBlank()) return;
        TenantId tenant = TenantId.of(c.getTenantId());
        java.util.UUID contractId = c.getId();
        AfterCommit.run(() -> {
            byte[] pdf = copy.get();
            var content = contentFor.apply(pdf != null);
            if (mailer != null) { mailer.send(tenant, contractId, to, subject, content, external, filename, pdf); return; }
            String html = za.co.handyflow.platform.shared.email.CustomerEmail.html(
                    new za.co.handyflow.platform.shared.email.CustomerEmail.Brand(null, null, null, "", null, ""), content);
            if (pdf != null) emailService.sendWithAttachment(to, subject, html, filename, pdf);
            else emailService.send(to, subject, html);
        });
    }

    private void tell(Contract c, String to, String subject, za.co.handyflow.platform.shared.email.CustomerEmail.Content content, boolean external) {
        tell(c, to, subject, content, external, null, null);
    }

    private boolean safeSms(String phone, String message) {
        if (phone == null || phone.isBlank()) {
            log.warn("Skipping SMS — no phone number available. message={}", truncate(message, 60));
            return false;
        }
        try {
            return smsService.send(phone, message);
        } catch (Exception e) {
            log.error("SMS send failed to={} (business action proceeds regardless): {}",
                    phone, e.getMessage(), e);
            return false;
        }
    }

    private static final DateTimeFormatter SAST_FMT =
            DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm")
                    .withZone(ZoneId.of("Africa/Johannesburg"));

    // ── OTP Rate limiting ─────────────────────────────────────────────────────
    // FIX: rate limiting is now database-backed via OtpRateLimit/
    // OtpRateLimitRepository instead of an in-memory ConcurrentHashMap — see
    // OtpRateLimit's Javadoc for why (same multi-instance problem as
    // OtpService.hashStore, fixed the same way: a table instead of Redis,
    // since this traffic volume doesn't justify standing up new
    // infrastructure). Semantics are UNCHANGED from the original
    // ConcurrentHashMap-based version — same thresholds, same window,
    // same lockout behavior on repeated failures — only the storage
    // mechanism changed.

    private static final int  MAX_OTP_REQUESTS = 3;
    private static final int  MAX_OTP_FAILURES = 5;
    private static final long RATE_WINDOW_MS   = 10 * 60 * 1_000L;

    private void checkOtpRateLimit(String partyId) {
        UUID partyUuid = UUID.fromString(partyId);
        // Pessimistic lock: makes this read-modify-write atomic across
        // instances, replacing what ConcurrentHashMap.compute(...) gave us
        // atomically within one JVM — see OtpRateLimitRepository's Javadoc.
        OtpRateLimit rate = otpRateLimitRepo.findByPartyIdForUpdate(partyUuid).orElse(null);

        if (rate == null) {
            otpRateLimitRepo.save(OtpRateLimit.startNewWindow(partyUuid, 1, 0));
            return;
        }
        if (rate.isWindowExpired(RATE_WINDOW_MS)) {
            rate.resetWindow(1, 0);
            otpRateLimitRepo.save(rate);
            return;
        }
        if (rate.getRequestCount() >= MAX_OTP_REQUESTS) {
            throw new IllegalStateException(
                    "Too many OTP requests. Please wait 10 minutes before trying again.");
        }
        rate.incrementRequestCount();
        otpRateLimitRepo.save(rate);
    }

    private void recordOtpFailure(String partyId) {
        UUID partyUuid = UUID.fromString(partyId);
        OtpRateLimit rate = otpRateLimitRepo.findByPartyIdForUpdate(partyUuid).orElse(null);

        if (rate == null) {
            otpRateLimitRepo.save(OtpRateLimit.startNewWindow(partyUuid, 0, 1));
            return;
        }
        rate.incrementFailCount();
        if (rate.getFailCount() >= MAX_OTP_FAILURES) {
            rate.lockOutRequests(MAX_OTP_REQUESTS);
        }
        otpRateLimitRepo.save(rate);
    }

    private void clearOtpFailures(String partyId) {
        UUID partyUuid = UUID.fromString(partyId);
        otpRateLimitRepo.findByPartyIdForUpdate(partyUuid).ifPresent(rate -> {
            rate.clearFailures();
            otpRateLimitRepo.save(rate);
        });
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Templates
    // ═══════════════════════════════════════════════════════════════════════════

    @Transactional
    public List<TemplateResponse> getTemplates(TenantId tenantId) {
        templateSeeder.seedForTenant(tenantId);
        return templateRepo.findAllActive(tenantId)
                .stream().map(this::toTemplateResponse).toList();
    }

    @Transactional
    public TemplateResponse createTemplate(TenantId tenantId, CreateTemplateRequest req) {
        ContractTemplate t = ContractTemplate.create(tenantId, req.name(),
                req.contractType(), req.description(), req.bodyTemplate(),
                req.variables(), false);
        t.edit(req.name(), req.contractType(), req.description(), req.bodyTemplate(), req.variables(),
                req.legalArea(), normaliseSigningMethod(req.requiredSigningMethod()));
        t.noteEditor(currentUserOrNull());
        templateRepo.save(t);
        return toTemplateResponse(t);
    }

    /** Edits a template that is still DRAFT or INTERNAL_REVIEW. Published wording is never edited in place: use a new version. */
    @Transactional
    public TemplateResponse updateTemplate(TenantId tenantId, UUID id, CreateTemplateRequest req) {
        ContractTemplate t = template(tenantId, id);
        t.edit(req.name(), req.contractType(), req.description(), req.bodyTemplate(), req.variables(),
                req.legalArea(), normaliseSigningMethod(req.requiredSigningMethod()));
        t.noteEditor(currentUserOrNull());
        templateRepo.save(t);
        return toTemplateResponse(t);
    }

    @Transactional
    public void archiveTemplate(TenantId tenantId, UUID id) {
        ContractTemplate t = template(tenantId, id);
        t.archive();
        templateRepo.save(t);
    }

    @Transactional
    public TemplateResponse submitTemplateForInternalReview(TenantId tenantId, UUID id) {
        ContractTemplate t = template(tenantId, id);
        t.submitForInternalReview();
        return toTemplateResponse(templateRepo.save(t));
    }

    @Transactional
    public TemplateResponse submitTemplateForLegalReview(TenantId tenantId, UUID id) {
        ContractTemplate t = template(tenantId, id);
        t.submitForLegalReview();
        return toTemplateResponse(templateRepo.save(t));
    }

    /**
     * Records a legal reviewer's outcome for this version. APPROVED or CONDITIONAL moves the template to APPROVED, ready to
     * publish; REJECTED sends it back to DRAFT. The review is evidence at a point in time, not a guarantee of compliance.
     */
    @Transactional
    public LegalReviewResponse recordTemplateLegalReview(TenantId tenantId, UUID id, RecordLegalReviewRequest req) {
        ContractTemplate t = template(tenantId, id);
        if (t.statusEnum() != TemplateStatus.LEGAL_REVIEW)
            throw new IllegalStateException("A legal review can only be recorded while the template is in LEGAL_REVIEW (it is " + t.getStatus() + ")");
        if (req.evidenceDocumentId() != null && documents.find(tenantId, req.evidenceDocumentId()).isEmpty())
            throw new IllegalArgumentException("The evidence document was not found");
        UUID recorder = currentUserOrNull();
        if (t.getLastEditedBy() != null && t.getLastEditedBy().equals(recorder)) {
            long others = othersWhoCouldRecordReview(tenantId, recorder);
            if (!TemplateReviewRules.mayRecord(t.getLastEditedBy(), recorder, others))
                throw new IllegalStateException(TemplateReviewRules.refusal(others));
        }
        ContractTemplateLegalReview r = ContractTemplateLegalReview.record(tenantId.getValue(), t.getId(), t.getTemplateVersion(),
                req.reviewerName(), req.reviewerProfessionalDetails(), req.reviewerOrganisation(), req.reviewDate(),
                req.legalArea(), req.jurisdiction(), req.scopeAssumptions(), req.outstandingIssues(), req.outcome(),
                req.nextReviewDate(), req.evidenceDocumentId(), currentUserOrNull());
        templateReviewRepo.save(r);
        if (ContractTemplateLegalReview.REJECTED.equals(r.getOutcome())) t.returnToDraft(); else t.markApproved();
        templateRepo.save(t);
        log.info("Legal review recorded for template={} v{} outcome={} reviewer={}", t.getId(), t.getTemplateVersion(), r.getOutcome(), r.getReviewerName());
        return toLegalReviewResponse(r);
    }

    /** People other than {@code recorder} who hold a permission that lets them record a template's legal review. */
    private long othersWhoCouldRecordReview(TenantId tenantId, UUID recorder) {
        if (staffRecipients == null) return 0;
        Set<UUID> ids = new HashSet<>();
        for (String permission : List.of("CONTRACTS_TEMPLATES", "CONTRACTS_MANAGE"))
            for (var r : staffRecipients.resolveByPermission(tenantId, permission, 50)) if (r.userId() != null) ids.add(r.userId());
        return SoleUserRules.otherApprovers(recorder, ids);
    }

    /** Withdraws a recorded review (for example the reviewer changed their view). A published template then stops being offered for new contracts. */
    @Transactional
    public LegalReviewResponse withdrawTemplateLegalReview(TenantId tenantId, UUID templateId, UUID reviewId, String reason) {
        ContractTemplate t = template(tenantId, templateId);
        ContractTemplateLegalReview r = templateReviewRepo.findByTenantIdAndIdAndTemplateId(tenantId.getValue(), reviewId, templateId)
                .orElseThrow(() -> new ResourceNotFoundException("Legal review", reviewId.toString()));
        if (r.isWithdrawn()) throw new IllegalStateException("This review was already withdrawn");
        r.withdraw(reason, currentUserOrNull());
        templateReviewRepo.save(r);
        if (t.statusEnum() == TemplateStatus.APPROVED) { t.returnToDraft(); templateRepo.save(t); }
        return toLegalReviewResponse(r);
    }

    static final String EVIDENCE_OWNER_TYPE = "CONTRACT_LEGAL_REVIEW";
    static final String EVIDENCE_CATEGORY = "LEGAL_REVIEW_EVIDENCE";

    /**
     * Stores the reviewer's signed-off review (or a replacement) against a recorded review. The first file creates the document;
     * later files are added as new versions so the earlier evidence is kept. Files go through the Documents module's checks
     * (type, size, malware-scan hook) and tenant isolation.
     */
    @Transactional
    public LegalReviewResponse uploadLegalReviewEvidence(TenantId tenantId, UUID templateId, UUID reviewId, DocumentsFacade.FileUpload file) {
        ContractTemplate t = template(tenantId, templateId);
        ContractTemplateLegalReview r = review(tenantId, templateId, reviewId);
        if (r.isWithdrawn()) throw new IllegalStateException("This review was withdrawn, so evidence can no longer be added");
        UUID actor = currentUserOrNull();
        if (r.getEvidenceDocumentId() != null && documents.find(tenantId, r.getEvidenceDocumentId()).isPresent()) {
            documents.addVersion(tenantId, r.getEvidenceDocumentId(), file, "Replacement evidence", null, actor);
        } else {
            DocumentsFacade.DocumentInfo d = documents.upload(tenantId, EVIDENCE_OWNER_TYPE, r.getId(), EVIDENCE_CATEGORY,
                    "Legal review evidence: " + t.getName() + " v" + r.getTemplateVersion(),
                    "Reviewed by " + r.getReviewerName() + " on " + r.getReviewDate(), null, file, actor);
            r.attachEvidence(d.id());
            templateReviewRepo.save(r);
        }
        log.info("Legal review evidence stored for template={} review={}", templateId, reviewId);
        return toLegalReviewResponse(r);
    }

    @Transactional(readOnly = true)
    public DocumentsFacade.Download downloadLegalReviewEvidence(TenantId tenantId, UUID templateId, UUID reviewId, Integer versionNo) {
        template(tenantId, templateId);
        ContractTemplateLegalReview r = review(tenantId, templateId, reviewId);
        if (r.getEvidenceDocumentId() == null) throw new ResourceNotFoundException("Legal review evidence", reviewId.toString());
        return documents.download(tenantId, r.getEvidenceDocumentId(), versionNo, currentUserOrNull());
    }

    private ContractTemplateLegalReview review(TenantId tenantId, UUID templateId, UUID reviewId) {
        return templateReviewRepo.findByTenantIdAndIdAndTemplateId(tenantId.getValue(), reviewId, templateId)
                .orElseThrow(() -> new ResourceNotFoundException("Legal review", reviewId.toString()));
    }

    @Transactional(readOnly = true)
    public List<LegalReviewResponse> getTemplateLegalReviews(TenantId tenantId, UUID templateId) {
        template(tenantId, templateId);
        return templateReviewRepo.findByTenantIdAndTemplateIdOrderByCreatedAtDesc(tenantId.getValue(), templateId)
                .stream().map(this::toLegalReviewResponse).toList();
    }

    /** Publishes an APPROVED template. The previous published version of the same template is superseded. */
    @Transactional
    public TemplateResponse publishTemplate(TenantId tenantId, UUID id) {
        ContractTemplate t = template(tenantId, id);
        String legal = legalStatus(t);
        if (!"APPROVED".equals(legal) && !"CONDITIONAL".equals(legal))
            throw new IllegalStateException("A template cannot be published without a current legal approval (status: " + legal + ")");
        approvals.assertApproved(tenantId, ApprovalAction.PUBLISH_TEMPLATE, id);
        t.publish();
        for (ContractTemplate other : templateRepo.findByFamily(tenantId, t.getFamilyId() != null ? t.getFamilyId() : t.getId())) {
            if (!other.getId().equals(t.getId()) && other.statusEnum() == TemplateStatus.PUBLISHED) {
                other.supersede();
                templateRepo.save(other);
            }
        }
        ContractTemplate saved = templateRepo.save(t);
        approvals.consume(tenantId, ApprovalAction.PUBLISH_TEMPLATE, id, TenantContext.getCurrentUserId());
        return toTemplateResponse(saved);
    }

    /** Starts a new DRAFT version of a published template. Only one open draft per template at a time. */
    @Transactional
    public TemplateResponse newTemplateVersion(TenantId tenantId, UUID id) {
        ContractTemplate t = template(tenantId, id);
        UUID family = t.getFamilyId() != null ? t.getFamilyId() : t.getId();
        boolean openDraft = templateRepo.findByFamily(tenantId, family).stream().anyMatch(o ->
                o.statusEnum() != TemplateStatus.PUBLISHED && o.statusEnum() != TemplateStatus.SUPERSEDED);
        if (openDraft) throw new IllegalStateException("This template already has a version in progress");
        ContractTemplate next = t.newVersion();
        next.noteEditor(currentUserOrNull());
        return toTemplateResponse(templateRepo.save(next));
    }

    private ContractTemplate template(TenantId tenantId, UUID id) {
        return templateRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Template", id.toString()));
    }

    private static String normaliseSigningMethod(String m) {
        if (m == null || m.isBlank()) return null;
        try { return SigningMethod.valueOf(m.trim().toUpperCase()).name(); }
        catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("requiredSigningMethod must be one of SIMPLE_ELECTRONIC, ADVANCED_ELECTRONIC, WET_INK, IN_PERSON");
        }
    }

    /**
     * Legal status of this exact template version: NOT_REVIEWED, APPROVED, CONDITIONAL, REJECTED, EXPIRED (next review date
     * passed) or WITHDRAWN. A template whose approval has expired or been withdrawn is no longer shown as approved.
     */
    /** For reporting: how many published templates sit in each legal-review state. */
    @Transactional(readOnly = true)
    public Map<String, Long> publishedTemplateLegalStatusCounts(TenantId tenantId) {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (ContractTemplate t : templateRepo.findAllActive(tenantId))
            if (t.statusEnum() == TemplateStatus.PUBLISHED) counts.merge(legalStatus(t), 1L, Long::sum);
        return counts;
    }

    private String legalStatus(ContractTemplate t) {
        return templateReviewRepo.findFirstByTenantIdAndTemplateIdAndTemplateVersionOrderByCreatedAtDesc(
                        t.getTenantId(), t.getId(), t.getTemplateVersion())
                .map(r -> {
                    if (r.isWithdrawn()) return "WITHDRAWN";
                    if (ContractTemplateLegalReview.REJECTED.equals(r.getOutcome())) return "REJECTED";
                    if (r.isExpired(za.co.handyflow.platform.contracting.domain.model.ContractClock.today())) return "EXPIRED";
                    return r.getOutcome();
                }).orElse("NOT_REVIEWED");
    }

    private String evidenceFileName(ContractTemplateLegalReview r) {
        if (r.getEvidenceDocumentId() == null) return null;
        return documents.find(TenantId.of(r.getTenantId()), r.getEvidenceDocumentId())
                .map(d -> d.current() == null ? null : d.current().fileName()).orElse(null);
    }

    private LegalReviewResponse toLegalReviewResponse(ContractTemplateLegalReview r) {
        return new LegalReviewResponse(r.getId(), r.getTemplateId(), r.getTemplateVersion(), r.getReviewerName(),
                r.getReviewerProfessionalDetails(), r.getReviewerOrganisation(), r.getReviewDate(), r.getLegalArea(),
                r.getJurisdiction(), r.getScopeAssumptions(), r.getOutstandingIssues(), r.getOutcome(), r.getNextReviewDate(),
                r.getEvidenceDocumentId(), evidenceFileName(r), r.isExpired(za.co.handyflow.platform.contracting.domain.model.ContractClock.today()), r.getWithdrawnAt(), r.getWithdrawnReason(), r.getCreatedAt());
    }

    // ═════════════════════════════════════════════════════
    // Contracts
    // ═════════════════════════════════════════════════════

    @Transactional(readOnly = true)
    public Page<ContractSummaryResponse> getContracts(TenantId tenantId, String status,
                                                      String type, Pageable pageable) {
        return getContracts(tenantId, status, type, null, pageable);
    }

    /** {@code search}: part of the contract number, title or a party's name (blank means no search). */
    @Transactional(readOnly = true)
    public Page<ContractSummaryResponse> getContracts(TenantId tenantId, String status,
                                                      String type, String search, Pageable pageable) {
        String pattern = za.co.handyflow.platform.contracting.domain.model.ContractSearchRules.pattern(search);
        Page<Contract> page = pattern == null
                ? contractRepo.findAllVisible(tenantId, status, type, hiddenFromMe(tenantId), pageable)
                : contractRepo.searchVisible(tenantId, status, type, hiddenFromMe(tenantId), pattern, pageable);
        Map<UUID, ContractSummaryResponse> byId = new HashMap<>();
        toSummaries(page.getContent()).forEach(s -> byId.put(s.id(), s));
        return page.map(c -> byId.get(c.getId()));
    }

    /** Confidential contracts this person may not open, to keep out of lists. Never empty (the query needs at least one value). */
    private List<UUID> hiddenFromMe(TenantId tenantId) {
        return confidentiality == null ? List.of(new UUID(0, 0)) : confidentiality.hiddenForQuery(tenantId);
    }

    /** Summaries for a set of contracts with two queries in total (parties and unresolved amendments), not two per contract. */
    private List<ContractSummaryResponse> toSummaries(List<Contract> contracts) {
        List<UUID> ids = contracts.stream().map(Contract::getId).toList();
        Map<UUID, List<ContractParty>> partiesByContract = ids.isEmpty() ? Map.of()
                : partyRepo.findByContractIds(ids).stream().collect(Collectors.groupingBy(ContractParty::getContractId));
        Map<UUID, Long> unresolvedByContract = ids.isEmpty() ? Map.of()
                : commentRepo.findUnresolvedAmendmentsForContracts(ids).stream()
                        .collect(Collectors.groupingBy(ContractComment::getContractId, Collectors.counting()));
        return contracts.stream().map(c -> {
            List<ContractParty> parties = partiesByContract.getOrDefault(c.getId(), List.of());
            long signed = parties.stream().filter(p -> "SIGNED".equals(p.getSigningStatus())).count();
            int unresolved = unresolvedByContract.getOrDefault(c.getId(), 0L).intValue();
            return toContractSummary(c, parties.size(), (int) signed, unresolved);
        }).toList();
    }

    @Transactional(readOnly = true)
    public ContractDashboardResponse getDashboard(TenantId tenantId) {
        Map<String, Long> statusCounts = new LinkedHashMap<>();
        contractRepo.countByStatus(tenantId, hiddenFromMe(tenantId)).forEach(r -> statusCounts.put((String) r[0], ((Number) r[1]).longValue()));
        Map<String, Long> typeCounts = new LinkedHashMap<>();
        contractRepo.countByType(tenantId, hiddenFromMe(tenantId)).forEach(r -> typeCounts.put((String) r[0], ((Number) r[1]).longValue()));
        long total = statusCounts.values().stream().mapToLong(Long::longValue).sum();

        LocalDate today = za.co.handyflow.platform.contracting.domain.model.ContractClock.today();
        List<Contract> expiring = contractRepo.findSignedEndingBetween(tenantId, today, today.plusDays(30), hiddenFromMe(tenantId))
                .stream().limit(20).toList();
        List<Contract> awaiting = contractRepo.findAllVisible(tenantId, "SENT", null, hiddenFromMe(tenantId), org.springframework.data.domain.PageRequest.of(0, 10)).getContent();

        return new ContractDashboardResponse(statusCounts, typeCounts, total,
                contractRepo.sumValueByStatus(tenantId, "SIGNED", hiddenFromMe(tenantId)), contractRepo.sumValueByStatus(tenantId, "SENT", hiddenFromMe(tenantId)),
                toSummaries(expiring), toSummaries(awaiting));
    }

    @Transactional(readOnly = true)
    public ContractResponse getContract(TenantId tenantId, UUID id) {
        Contract c = findActive(tenantId, id);
        List<ContractParty> parties = partyRepo.findByContract(id);
        c.setParties(parties);
        return toContractResponse(c);
    }

    /** Makes sure the tenant has the standard templates. */
    @Transactional
    public void seedTemplates(TenantId tenantId) {
        templateSeeder.seedForTenant(tenantId);
    }

    @Transactional
    public ContractResponse createContract(TenantId tenantId, CreateContractRequest req,
                                           UUID createdByUserId) {
        templateSeeder.seedForTenant(tenantId);

        String body = req.body();
        String requiredSigningMethod = null;
        // A template named on the request is always checked (published, legally reviewed, not withdrawn), whether its text is used or
        // the caller sent their own body: the contract still claims to come from that template and carries its signing method.
        if (req.templateId() != null) {
            ContractTemplate tmpl = templateRepo.findActiveById(tenantId, req.templateId())
                    .orElseThrow(() -> new ResourceNotFoundException("Template",
                            req.templateId().toString()));
            if (tmpl.statusEnum() != TemplateStatus.PUBLISHED)
                throw new IllegalStateException("Only published templates can be used to create a contract (this one is " + tmpl.getStatus() + ")");
            String legal = legalStatus(tmpl);
            if ("EXPIRED".equals(legal) || "WITHDRAWN".equals(legal) || "REJECTED".equals(legal))
                throw new IllegalStateException("This template's legal approval is " + legal.toLowerCase() + ". It needs a new legal review before it can be used.");
            if (body == null) body = tmpl.getBodyTemplate();
            requiredSigningMethod = tmpl.getRequiredSigningMethod();
        }
        if (body == null) body = "<p>Contract body — edit to add content.</p>";

        // Sanitise variable values before substitution to prevent HTML injection
        if (req.variables() != null && !req.variables().isEmpty()) {
            Map<String, String> safeVars = new HashMap<>();
            for (var entry : req.variables().entrySet())
                safeVars.put(entry.getKey(),
                        HtmlUtils.htmlEscape(entry.getValue() != null ? entry.getValue() : ""));
            body = variableResolver.resolve(body, safeVars);
        }

        String   number   = numberGen.next(tenantId);
        Contract contract = Contract.create(tenantId, number, req.title(),
                req.contractType(), body, req.templateId(), createdByUserId);

        if (req.startDate() != null || req.endDate() != null)
            contract.setDates(req.startDate(), req.endDate());
        if (req.valueAmount() != null) contract.setValueAmount(req.valueAmount());
        if (req.notes()       != null) contract.setNotes(req.notes());
        if (req.renewalNoticeDays() != null)
            contract.setAutoRenew(req.autoRenew(), req.renewalNoticeDays());

        if (req.currency() != null && !req.currency().isBlank()) contract.setCurrency(req.currency());
        if (requiredSigningMethod != null) contract.setRequiredSigningMethod(requiredSigningMethod);
        contractRepo.save(contract);
        redline.snapshot(tenantId, contract, "CREATED", null, createdByUserId);
        log.info("Created contract={} tenant={}", number, tenantId);
        emit(contract, za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.Type.CREATED, null);
        meter(contract, za.co.handyflow.platform.contracting.domain.model.ContractUsageRules.CONTRACTS_CREATED, 1);
        return toContractResponse(contract);
    }

    /**
     * NEW: fills in remaining {{template}} variables (or edits the other
     * peripheral fields) on a contract that's still DRAFT or UNDER_REVIEW —
     * there was previously no way to do this at all once a contract was
     * created with blanks left in it (see ContractsTab.tsx's "Leave blank
     * to fill in later" flow), which meant sendForSigning()'s unresolved-
     * variable check was a dead end with no path back to actually finish
     * the contract short of deleting and recreating it.
     * <p>
     * Resolves variables against the contract's CURRENT body, not a
     * re-fetched template — c.getBody() already holds whatever {{tokens}}
     * are still unresolved (anything already filled at creation time was
     * already substituted and is no longer present as a token), so this
     * is exactly the same incremental-fill behavior createContract() uses,
     * just applied a second time. All other fields are optional partial
     * updates — only touched when actually provided.
     * <p>
     * Editability itself (DRAFT/UNDER_REVIEW only) is NOT checked here —
     * every mutator this calls (updateBody(), setDates(), etc.) already
     * self-guards via Contract.assertEditable(), consistent with this
     * codebase's existing convention of keeping status-transition rules on
     * the entity rather than the service.
     */
    @Transactional
    public ContractResponse updateContract(TenantId tenantId, UUID id, UpdateContractRequest req) {
        Contract c = findActive(tenantId, id);
        String bodyBefore = c.getBody();

        if (req.variables() != null && !req.variables().isEmpty()) {
            Map<String, String> safeVars = new HashMap<>();
            for (var entry : req.variables().entrySet())
                safeVars.put(entry.getKey(),
                        HtmlUtils.htmlEscape(entry.getValue() != null ? entry.getValue() : ""));
            String newBody = variableResolver.resolve(c.getBody() != null ? c.getBody() : "", safeVars);
            c.updateBody(newBody);
        }

        // setDates()/setAutoRenew() take both their params together, so a
        // partial update (only startDate provided, say) must be merged
        // against the existing value rather than nulling the other one out.
        if (req.startDate() != null || req.endDate() != null) {
            LocalDate newStart = req.startDate() != null ? req.startDate() : c.getStartDate();
            LocalDate newEnd    = req.endDate()   != null ? req.endDate()   : c.getEndDate();
            c.setDates(newStart, newEnd);
        }
        if (req.valueAmount() != null) c.setValueAmount(req.valueAmount());
        if (req.currency() != null && !req.currency().isBlank()) c.setCurrency(req.currency());
        if (req.notes()       != null) c.setNotes(req.notes());
        if (req.autoRenew() != null || req.renewalNoticeDays() != null) {
            boolean newAutoRenew   = req.autoRenew() != null ? req.autoRenew() : c.isAutoRenew();
            int     newNoticeDays  = req.renewalNoticeDays() != null ? req.renewalNoticeDays() : c.getRenewalNoticeDays();
            c.setAutoRenew(newAutoRenew, newNoticeDays);
        }

        contractRepo.save(c);
        if (!Objects.equals(bodyBefore, c.getBody())) redline.snapshot(tenantId, c, "EDITED", "Variables filled in", currentUserOrNull());
        c.setParties(partyRepo.findByContract(id));
        log.info("Updated contract={} tenant={}", c.getContractNumber(), tenantId);
        return toContractResponse(c);
    }

    @Transactional
    public ContractResponse submitForReview(TenantId tenantId, UUID id) {
        Contract c = findActive(tenantId, id);
        c.submitForReview();
        contractRepo.save(c);
        c.setParties(partyRepo.findByContract(id));
        return toContractResponse(c);
    }

    @Transactional
    public ContractResponse sendForSigning(TenantId tenantId, UUID id) {
        // Locked, like every negotiation and redline action on this contract, so a revision being applied cannot be overwritten by a
        // send that read the body just before it (and the lock order stays contract row, then negotiation row).
        Contract c = contractRepo.findForUpdate(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Contract", id.toString()));
        signingPolicy.assertCanSign(c);
        String notAllowed = za.co.handyflow.platform.contracting.domain.model.ESigningRules.problem(c.getContractType(), c.getTitle(), c.getStartDate(), c.getEndDate());
        if (notAllowed != null) throw new za.co.handyflow.platform.shared.HandyFlowException(notAllowed, org.springframework.http.HttpStatus.UNPROCESSABLE_ENTITY, "NOT_E_SIGNABLE");
        authority.assertCurrentUser(tenantId, AuthorityAction.APPROVE, c);   // sending commits the organisation; delegated authority, when enforced
        List<ContractParty> parties = partyRepo.findByContract(id);
        c.setParties(parties);

        if (parties.isEmpty())
            throw new IllegalStateException("Add at least one party before sending for signing");

        // FIX §7: Use ContractVariableResolver.findUnresolved() instead of raw regex
        List<String> unresolved = variableResolver.findUnresolved(c.getBody() != null ? c.getBody() : "");
        if (!unresolved.isEmpty())
            throw new IllegalStateException(
                    "Contract has unresolved variables: " + String.join(", ", unresolved));

        // Published risk rules marked "blocks sending" (none exist unless the legal reviewer publishes some)
        riskService.assertNoBlockingFindings(tenantId, c);

        // Counterparty negotiation (none unless one was opened): nothing pending, final wording pinned
        negotiationService.assertReadyForSigning(tenantId, c);

        // Maker-checker (when the tenant requires it): a second person has approved exactly this wording and these parties
        approvals.assertApproved(tenantId, ApprovalAction.SEND_FOR_SIGNING, c.getId());

        // Lock body — SHA-256 hash prevents tamper after sending
        String bodyHash = signingTokenService.sha256(c.getBody() != null ? c.getBody() : "");
        c.lockBody(bodyHash);
        c.send();
        contractRepo.save(c);
        approvals.consume(tenantId, ApprovalAction.SEND_FOR_SIGNING, c.getId(), TenantContext.getCurrentUserId());
        emit(c, za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.Type.SENT, null);
        negotiationService.freezeOnSend(tenantId, c, TenantContext.getCurrentUserId());

        // Links go out in signing order: only the first group (lowest order number; parties sharing a number sign together)
        // gets one now. Each later group gets its link when the group before it has signed (see notifyNextParty).
        int firstOrder = parties.stream().mapToInt(ContractParty::getSigningOrder).min().orElse(1);
        for (ContractParty party : parties) {
            if (party.getSigningOrder() != firstOrder) continue;
            deliverLink(tenantId, c, party, false);
        }

        log.info("Contract {} sent for signing — {} parties", c.getContractNumber(), parties.size());
        return toContractResponse(c);
    }

    @Transactional
    public ContractResponse terminate(TenantId tenantId, UUID id, String reason) {
        Contract c = findActive(tenantId, id);
        authority.assertCurrentUser(tenantId, AuthorityAction.TERMINATE, c);
        approvals.assertApproved(tenantId, ApprovalAction.TERMINATE, id);
        c.terminate(reason);
        contractRepo.save(c);
        approvals.consume(tenantId, ApprovalAction.TERMINATE, id, TenantContext.getCurrentUserId());
        c.setParties(partyRepo.findByContract(id));
        records.contractEnded(tenantId, c);   // the retention clock starts today
        log.info("Contract {} terminated: {}", c.getContractNumber(), reason);
        // FIX: nobody was previously notified of a termination at all — see
        // sendTerminationNotifications()'s Javadoc.
        sendTerminationNotifications(c, reason);
        return toContractResponse(c);
    }

    // ── Withdraw a contract that was sent for signing ─────────────────────────

    /**
     * Cancels the signing attempt: every signing link is revoked, waiting codes are discarded, the contract becomes WITHDRAWN and
     * everyone it was sent to is told. Views, code attempts and signatures already recorded stay. A contract every party has signed
     * is not withdrawn; it is ended through termination or an amendment.
     */
    @Transactional
    public ContractResponse withdraw(TenantId tenantId, UUID id, String reason) {
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 10)
            throw new IllegalArgumentException("Say why the contract is being withdrawn (at least 10 characters)");
        Contract c = contractRepo.findForUpdate(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Contract", id.toString()));
        authority.assertCurrentUser(tenantId, AuthorityAction.APPROVE, c);
        approvals.assertApproved(tenantId, ApprovalAction.WITHDRAW, id);
        List<ContractParty> parties = partyRepo.findByContract(id);
        c.setParties(parties);
        c.withdraw();   // refuses unless SENT, and refuses a fully signed contract
        contractRepo.save(c);

        int links = 0;
        int codes = 0;
        for (ContractParty p : parties) {
            links += revokeActiveTokens(p.getId());
            codes += otpService.invalidate(p.getId().toString());
        }
        UUID actor = currentUserOrNull();
        int signed = (int) parties.stream().filter(p -> "SIGNED".equals(p.getSigningStatus())).count();
        withdrawalRepo.save(ContractWithdrawal.of(tenantId.getValue(), id, actor, why, c.getBodyHash(), links, codes, signed, parties.size()));
        approvals.consume(tenantId, ApprovalAction.WITHDRAW, id, actor);
        log.info("Contract {} withdrawn: {} links revoked, {} codes discarded", c.getContractNumber(), links, codes);
        emit(c, za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.Type.WITHDRAWN, null);

        String when = SAST_FMT.format(Instant.now());
        for (ContractParty p : parties) {
            if (p.getEmail() != null && !p.getEmail().isBlank())
                tell(c, p.getEmail(), "Signing request withdrawn: " + c.getTitle(),
                        ContractEmails.withdrawn(p.getFullName(), c.getTitle(), c.getContractNumber(), why, when), true);
        }
        return toContractResponse(c);
    }

    /**
     * A new draft made from a withdrawn contract. The withdrawn record is not touched: it keeps its text, hash and signatures. The
     * draft has a new number, its own history, and goes through approval and signing from the start with new links.
     */
    @Transactional
    public ContractResponse reviseWithdrawn(TenantId tenantId, UUID id) {
        Contract withdrawn = contractRepo.findForUpdate(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Contract", id.toString()));
        if (!withdrawn.isRevisable())
            throw new IllegalStateException("Only a withdrawn or declined contract can be revised into a new draft");
        if (contractRepo.findRevisionOf(tenantId, id).isPresent())
            throw new IllegalStateException("A new draft has already been made from this withdrawn contract");
        UUID actor = currentUserOrNull();
        Contract draft = Contract.reviseFrom(withdrawn, numberGen.next(tenantId), actor);
        contractRepo.save(draft);
        List<ContractParty> copied = new java.util.ArrayList<>();
        for (ContractParty p : partyRepo.findByContract(id)) {
            ContractParty n = ContractParty.create(tenantId, draft.getId(), p.getPartyType(), p.getPartyRole(), p.getFullName(),
                    p.getEmail(), p.getPhone(), p.getCompanyName(), p.getSigningOrder());
            partyRepo.save(n);
            copied.add(n);
        }
        draft.setParties(copied);
        redline.snapshot(tenantId, draft, "REVISED_FROM_WITHDRAWN", (withdrawn.isDeclined() ? "Made from declined " : "Made from ") + withdrawn.getContractNumber(), actor);
        log.info("Contract {} revised from withdrawn {}", draft.getContractNumber(), withdrawn.getContractNumber());
        return toContractResponse(draft);
    }

    @Transactional(readOnly = true)
    public Optional<ContractWithdrawal> getWithdrawal(TenantId tenantId, UUID id) {
        findActive(tenantId, id);
        return withdrawalRepo.findByContract(tenantId.getValue(), id);
    }

    @Transactional(readOnly = true)
    public Optional<UUID> getRevisionId(TenantId tenantId, UUID id) {
        return contractRepo.findRevisionOf(tenantId, id).map(Contract::getId);
    }

    // ── Resend signing link ────────────────────────────────────────────────────

    @Transactional
    public PartyResponse resendSigningLink(TenantId tenantId, UUID contractId, UUID partyId) {
        Contract c = findActive(tenantId, contractId);
        if (!"SENT".equals(c.getStatus()))
            throw new IllegalStateException("Contract must be SENT to resend a signing link");

        UUID issuer = currentUserOrNull();
        if (issuer != null) publicRateLimiter.checkReissue(issuer, contractId);

        // Row lock: two simultaneous reissues for the same signer run one after the other, so only one link is ever valid.
        ContractParty party = partyRepo.findByTenantAndIdForUpdate(tenantId, partyId)
                .orElseThrow(() -> new ResourceNotFoundException("Party", partyId.toString()));

        if ("SIGNED".equals(party.getSigningStatus()))
            throw new IllegalStateException(party.getFullName() + " has already signed this contract");
        if ("DECLINED".equals(party.getSigningStatus()))
            throw new IllegalStateException(party.getFullName() + " has declined. " +
                    "Withdraw the declination before resending.");

        boolean earlierUnsigned = partyRepo.findByContract(contractId).stream()
                .anyMatch(o -> o.getSigningOrder() < party.getSigningOrder() && !"SIGNED".equals(o.getSigningStatus()));
        if (earlierUnsigned)
            throw new IllegalStateException(party.getFullName() + " signs after earlier parties, and their turn has not come yet");

        IssuedLink issued = issueSigningToken(tenantId, c.getId(), partyId);
        String signUrl = issued.url();
        boolean emailQueued = party.getEmail() != null && !party.getEmail().isBlank();
        boolean smsSent = false;

        // FIX: see the matching comment in sendForSigning() above — no longer
        // duplicating the raw token onto ContractParty.

        // Resend email
        if (party.getEmail() != null && !party.getEmail().isBlank()) {
            tell(c, party.getEmail(), "Reminder: Please sign " + c.getTitle(),
                    ContractEmails.signingInvitation(party.getFullName(), c.getTitle(), c.getContractNumber(),
                            c.getContractType().replace("_", " "), signUrl, true), true);
            party.setEmailSentAt(Instant.now());
            partyRepo.save(party);
        }

        boolean hasPhone = party.getPhone() != null && !party.getPhone().isBlank();
        if (hasPhone) {
            smsSent = safeSms(party.getPhone(),
                    "HandyFlow reminder: Sign \"" + truncate(c.getTitle(), 40)
                            + "\" at: " + signUrl);
        }
        // If delivery failed the new link stays valid but nobody can read it back from the database; staff retry with Resend.
        issued.token().recordDelivery(emailQueued || smsSent ? "QUEUED" : (hasPhone ? "FAILED" : "NO_CHANNEL"));
        signingTokenRepo.save(issued.token());

        log.info("Signing link reissued for party={} contract={} by={} delivery={}", partyId, c.getContractNumber(),
                issuer, issued.token().getDeliveryStatus());
        return toPartyResponse(party);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Parties
    // ═══════════════════════════════════════════════════════════════════════════

    /** Parties are added while the contract is still being prepared. Once it is out for signing the list is fixed (withdraw it and revise). */
    private Contract requirePartiesEditable(TenantId tenantId, UUID contractId, String what) {
        Contract c = findActive(tenantId, contractId);
        if (!List.of("DRAFT", "UNDER_REVIEW").contains(c.getStatus()))
            throw new IllegalStateException("You cannot " + what + " once a contract has been sent for signing (this one is " + c.getStatus()
                    + "). Withdraw it and make a new draft instead.");
        return c;
    }

    private String checkedEmail(String raw) {
        String email = raw == null ? "" : raw.trim();
        if (!email.isEmpty() && !EMAIL.matcher(email).matches())
            throw new IllegalArgumentException("\"" + email + "\" is not a valid email address");
        return email.isEmpty() ? null : email;
    }

    @Transactional
    public PartyResponse addParty(TenantId tenantId, UUID contractId, AddPartyRequest req) {
        requirePartiesEditable(tenantId, contractId, "add a party");
        String email = checkedEmail(req.email());
        // Left blank, the party signs after everyone already added. The same number as another party means they sign together.
        int order = req.signingOrder() != null ? req.signingOrder()
                : partyRepo.findByContract(contractId).stream().mapToInt(ContractParty::getSigningOrder).max().orElse(0) + 1;
        if (order < 1) throw new IllegalArgumentException("Signing order must be 1 or more");
        ContractParty party = ContractParty.create(tenantId, contractId,
                req.partyType(), req.partyRole(), req.fullName(),
                email, req.phone(), req.companyName(), order);
        partyRepo.save(party);
        return toPartyResponse(party);
    }

    /**
     * Draft or under review: anything about the party may change. Out for signing: only where an unsigned signer is reached (a typo in the
     * email or phone), and whatever was already sent to the old address is cancelled so only the corrected one works.
     */
    @Transactional
    public PartyResponse updateParty(TenantId tenantId, UUID contractId, UUID partyId, AddPartyRequest req) {
        Contract c = findActive(tenantId, contractId);
        ContractParty party = partyRepo.findByTenantAndId(tenantId, partyId)
                .filter(p -> p.getContractId().equals(contractId))
                .orElseThrow(() -> new ResourceNotFoundException("Party", partyId.toString()));
        String email = checkedEmail(req.email());
        if (List.of("DRAFT", "UNDER_REVIEW").contains(c.getStatus())) {
            int order = req.signingOrder() != null ? req.signingOrder() : party.getSigningOrder();
            if (order < 1) throw new IllegalArgumentException("Signing order must be 1 or more");
            party.editDetails(req.partyType(), req.partyRole(), req.fullName(), email, req.phone(), req.companyName(), order);
        } else if ("SENT".equals(c.getStatus())) {
            if ("SIGNED".equals(party.getSigningStatus()) || "DECLINED".equals(party.getSigningStatus()))
                throw new IllegalStateException("This party has already " + party.getSigningStatus().toLowerCase() + ", so their details are on record and cannot change.");
            if (!java.util.Objects.equals(party.getFullName(), req.fullName()) || !java.util.Objects.equals(party.getPartyRole(), req.partyRole()))
                throw new IllegalStateException("Once a contract is sent only an email or phone can be corrected. To change who signs, withdraw it and make a new draft.");
            party.changeContact(email, req.phone());
            revokeActiveTokens(party.getId());
            otpService.invalidate(party.getId().toString());
        } else {
            throw new IllegalStateException("The parties of a " + c.getStatus() + " contract cannot be changed.");
        }
        partyRepo.save(party);
        return toPartyResponse(party);
    }

    @Transactional
    public void removeParty(TenantId tenantId, UUID contractId, UUID partyId) {
        requirePartiesEditable(tenantId, contractId, "remove a party");
        ContractParty party = partyRepo.findByTenantAndId(tenantId, partyId)
                .filter(p -> p.getContractId().equals(contractId))
                .orElseThrow(() -> new ResourceNotFoundException("Party", partyId.toString()));
        partyRepo.delete(party);
    }

    private static final java.util.regex.Pattern EMAIL =
            java.util.regex.Pattern.compile("^[A-Za-z0-9._%+'-]+@[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$");

    @Transactional
    public PartyResponse requestOtp(TenantId tenantId, UUID contractId, UUID partyId) {
        Contract c = findActive(tenantId, contractId);
        List<ContractParty> parties = partyRepo.findByContract(contractId);
        c.setParties(parties);

        if (!"SENT".equals(c.getStatus()))
            throw new IllegalStateException("Contract must be SENT before OTP can be requested");

        ContractParty party = partyRepo.findByTenantAndId(tenantId, partyId)
                .orElseThrow(() -> new ResourceNotFoundException("Party", partyId.toString()));
        if (OtpChannelRules.first(party.getPhone(), party.getEmail()) == OtpChannelRules.Channel.NONE)
            throw new IllegalStateException("This party has no phone number or email address, so a code cannot be sent. Add one first.");

        checkOtpRateLimit(partyId.toString());
        enforceSigningOrder(c, party);

        String otp = otpService.generateAndStore(partyId.toString());
        party.markOtpSent();
        partyRepo.save(party);
        deliverOtp(c, party, otp);

        log.info("OTP generated for partyId={} contractId={}", partyId, contractId);
        return toPartyResponse(party);
    }

    @Transactional
    public ContractResponse signContract(TenantId tenantId, UUID contractId,
                                         UUID partyId, SignContractRequest req,
                                         String ipAddress, String userAgent,
                                         UUID witnessedByUserId) {
        contractRepo.lockRow(tenantId.getValue(), contractId);   // one signature at a time, so the last one is never missed
        Contract c = findActive(tenantId, contractId);
        requireOpenForSigning(c);
        if (!Boolean.TRUE.equals(req.consent()))
            throw new IllegalArgumentException("Tick the box to confirm you have read the contract and agree to sign it electronically.");
        signingPolicy.assertCanSign(c);
        List<ContractParty> parties = partyRepo.findByContract(contractId);
        c.setParties(parties);

        ContractParty party = parties.stream()
                .filter(p -> p.getId().equals(partyId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Party", partyId.toString()));

        // Signing for someone else needs signing authority when the organisation enforces delegated authority; approval authority is not enough.
        if (witnessedByUserId != null) authority.assertCurrentUser(tenantId, AuthorityAction.SIGN, c);
        // Staff recording a signature for someone else can be put behind a second person's approval (off unless the tenant switches it on).
        if (witnessedByUserId != null) approvals.assertApproved(tenantId, ApprovalAction.SIGN_ON_BEHALF, partyId);

        if (!otpService.verify(partyId.toString(), req.otpCode())) {
            recordOtpFailure(partyId.toString());
            throw new IllegalArgumentException("Invalid or expired OTP");
        }
        clearOtpFailures(partyId.toString());

        // FIX: this method already existed with the full correct logic
        // (OTP verification, signature recording, all-parties-signed check,
        // notifications) but was never actually called from anywhere —
        // ContractingController had no endpoint wired to it at all, despite
        // the frontend (ContractsTab.tsx) calling
        // POST /{id}/parties/{partyId}/sign expecting exactly this. Only
        // change needed here was threading witnessedByUserId through to the
        // audit trail — see ContractSignature.witnessedByUserId's Javadoc.
        recordSignature(tenantId, contractId, partyId, party, req, ipAddress, userAgent, witnessedByUserId);
        emit(c, za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.Type.PARTY_SIGNED, partyId);
        meter(c, za.co.handyflow.platform.contracting.domain.model.ContractUsageRules.SIGNATURES, 1);
        if (witnessedByUserId != null) approvals.consume(tenantId, ApprovalAction.SIGN_ON_BEHALF, partyId, witnessedByUserId);

        // Reload parties after signature
        parties = partyRepo.findByContract(contractId);
        c.setParties(parties);

        if (c.allPartiesSigned()) {
            c.markSigned();
            contractRepo.save(c);
            log.info("Contract {} fully signed", c.getContractNumber());
            // Notices go after the commit, with the stored executed copy attached, so every party holds the same file.
            records.contractSigned(tenantId, c.getId(), pdf -> AfterCommit.nowCommitted(() -> sendFullyExecutedNotifications(c, pdf)));
        } else {
            // Notify next party it's their turn (enforced signing order)
            notifyNextParty(c, parties);
        }

        return toContractResponse(c);
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Public signing (token-authenticated, no JWT)
    // ═══════════════════════════════════════════════════════════════════════════

    @Transactional
    public PublicContractView getPublicContractView(TenantId tenantId, UUID contractId,
                                                    UUID partyId, String token) {
        Contract c = findActive(tenantId, contractId);
        List<ContractParty> parties = partyRepo.findByContract(contractId);
        c.setParties(parties);

        ContractParty me = parties.stream()
                .filter(p -> p.getId().equals(partyId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Party", partyId.toString()));

        ContractSigningToken st = findValidToken(token);

        if (me.getViewedAt() == null) {
            me.setViewedAt(Instant.now());
            partyRepo.save(me);
        }

        List<OtherPartyView> others = parties.stream()
                .filter(p -> !p.getId().equals(partyId))
                .map(p -> new OtherPartyView(p.getFullName(), p.getPartyRole(),
                        p.getCompanyName(), p.getSigningOrder(),
                        p.getSigningStatus(), p.getSignedAt()))
                .toList();

        List<CommentView> comments = commentRepo.findByContract(contractId)
                .stream().map(comm -> toCommentViewWithParties(comm, parties)).toList();

        PublicPartyView myView = new PublicPartyView(
                me.getId(), me.getFullName(), me.getPartyRole(), me.getPartyType(),
                me.getCompanyName(), me.getEmail(), maskPhone(me.getPhone()),
                me.getSigningOrder(), me.getSigningStatus());

        Sender sender = senderOf(tenantId);
        return new PublicContractView(
                c.getId(), c.getContractNumber(), c.getTitle(), c.getContractType(),
                c.getStatus(), HtmlSanitizer.clean(c.getBody()), c.getStartDate(), c.getEndDate(),
                c.getValueAmount(), c.getCurrency(), c.getNotes(),
                myView, others,
                "SIGNED".equals(me.getSigningStatus()), me.getSignedAt(),
                st.getExpiresAt(), c.getBodyHash(), comments,
                sender.name(), sender.accent(), sender.logo());
    }

    private record Sender(String name, String accent, String logo) {}

    /** The company that sent the contract, as the signing page shows it. All null when the company cannot be found. */
    private Sender senderOf(TenantId tenantId) {
        try {
            if (tenantFacade != null) {
                var d = tenantFacade.findTenantDetails(tenantId);
                if (d.isPresent()) {
                    var b = za.co.handyflow.platform.shared.document.DocumentBranding.of(d.get().companyName(),
                            tenantFacade.findBrandColor(tenantId).orElse(null), d.get().logoUrl(), null, true);
                    return new Sender(b.companyName(), b.accent(), b.logoDataUri());
                }
            }
        } catch (RuntimeException e) {
            log.warn("Sender branding unavailable for tenant {}: {}", tenantId, e.getMessage());
        }
        return new Sender(null, null, null);
    }

    @Transactional
    public String requestOtpByToken(TenantId tenantId, UUID contractId, UUID partyId) {
        Contract c = findActive(tenantId, contractId);
        List<ContractParty> parties = partyRepo.findByContract(contractId);
        c.setParties(parties);

        if (!"SENT".equals(c.getStatus()))
            throw new IllegalStateException("Contract is no longer open for signing");

        ContractParty party = parties.stream()
                .filter(p -> p.getId().equals(partyId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Party", partyId.toString()));

        if ("SIGNED".equals(party.getSigningStatus()))
            throw new IllegalStateException("You have already signed this contract");
        if ("DECLINED".equals(party.getSigningStatus()))
            throw new IllegalStateException("You have declined this contract. Contact the sender to restart.");
        if (OtpChannelRules.first(party.getPhone(), party.getEmail()) == OtpChannelRules.Channel.NONE)
            throw new IllegalStateException("No phone number or email address is registered for you — contact the sender");

        checkOtpRateLimit(partyId.toString());
        enforceSigningOrder(c, party);

        String otp = otpService.generateAndStore(partyId.toString());
        party.markOtpSent();
        partyRepo.save(party);
        OtpChannelRules.Channel used = deliverOtp(c, party, otp);

        log.info("OTP issued via token flow for partyId={} contractId={} channel={}", partyId, contractId, used);
        return used.name();
    }

    /** Sends the code by text when there is a phone, and by email when there is not or the text failed. Returns what was used. */
    private OtpChannelRules.Channel deliverOtp(Contract c, ContractParty party, String otp) {
        OtpChannelRules.Channel first = OtpChannelRules.first(party.getPhone(), party.getEmail());
        boolean smsSent = false;
        if (first == OtpChannelRules.Channel.SMS) {
            smsSent = safeSms(party.getPhone(), EmailTemplates.otpSmsText(otp, c.getTitle()));
            meter(c, za.co.handyflow.platform.contracting.domain.model.ContractUsageRules.OTP_SMS, 1);
            if (!smsSent) log.warn("SMS delivery failed for party={} — trying email", party.getId());
        }
        if (first == OtpChannelRules.Channel.EMAIL || OtpChannelRules.emailFallback(smsSent, party.getEmail())) {
            meter(c, za.co.handyflow.platform.contracting.domain.model.ContractUsageRules.OTP_EMAIL, 1);
            tell(c, party.getEmail(), "Your signing code for " + c.getTitle(),
                    ContractEmails.otp(party.getFullName(), otp, c.getTitle()), true);
            return OtpChannelRules.Channel.EMAIL;
        }
        return smsSent ? OtpChannelRules.Channel.SMS : OtpChannelRules.Channel.NONE;
    }

    @Transactional
    public SigningResultView signByToken(TenantId tenantId, UUID contractId,
                                         UUID partyId, SignContractRequest req,
                                         String ipAddress, String userAgent, String token) {
        contractRepo.lockRow(tenantId.getValue(), contractId);   // one signature at a time, so the last one is never missed
        Contract c = findActive(tenantId, contractId);
        requireOpenForSigning(c);
        signingPolicy.assertCanSign(c);
        List<ContractParty> parties = partyRepo.findByContract(contractId);
        c.setParties(parties);

        ContractParty party = parties.stream()
                .filter(p -> p.getId().equals(partyId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Party", partyId.toString()));

        if ("SIGNED".equals(party.getSigningStatus()))
            throw new IllegalStateException("You have already signed this contract");

        ContractSigningToken st = findValidToken(token);

        if (!otpService.verify(partyId.toString(), req.otpCode())) {
            recordOtpFailure(partyId.toString());
            throw new IllegalArgumentException("Incorrect OTP. Please request a new one if this persists.");
        }
        clearOtpFailures(partyId.toString());

        recordSignature(tenantId, contractId, partyId, party, req, ipAddress, userAgent, null);
        emit(c, za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.Type.PARTY_SIGNED, partyId);
        meter(c, za.co.handyflow.platform.contracting.domain.model.ContractUsageRules.SIGNATURES, 1);

        // Mark token consumed — single-use
        st.setUsedAt(Instant.now());
        signingTokenRepo.save(st);

        // Reload
        parties = partyRepo.findByContract(contractId);
        c.setParties(parties);

        boolean fullyExecuted = false;
        if (c.allPartiesSigned()) {
            c.markSigned();
            contractRepo.save(c);
            fullyExecuted = true;
            log.info("Contract {} fully executed via public signing", c.getContractNumber());
            records.contractSigned(TenantId.of(c.getTenantId()), c.getId(), pdf -> AfterCommit.nowCommitted(() -> sendFullyExecutedNotifications(c, pdf)));
        } else {
            notifyNextParty(c, parties);
        }

        return new SigningResultView(
                c.getId(), c.getContractNumber(), c.getTitle(), fullyExecuted,
                party.getFullName(), party.getSignedAt(),
                fullyExecuted
                        ? "All parties have signed. A confirmation has been emailed to all parties."
                        : "Your signature has been recorded. Awaiting the remaining parties.");
    }

    /**
     * A signer says no. The contract ends as DECLINED: nobody else can sign it, every signing link and waiting code is cancelled, the
     * record and the signatures already made stay, and the other parties and the tenant's staff are told. A new draft can be made from
     * it, as from a withdrawn contract.
     */
    @Transactional
    public void declineByToken(TenantId tenantId, UUID contractId, UUID partyId, String reason) {
        Contract c = contractRepo.findForUpdate(tenantId.getValue(), contractId)
                .orElseThrow(() -> new ResourceNotFoundException("Contract", contractId.toString()));
        if (!"SENT".equals(c.getStatus()))
            throw new IllegalStateException("This contract is no longer open for signing");
        List<ContractParty> parties = partyRepo.findByContract(contractId);

        ContractParty party = parties.stream()
                .filter(p -> p.getId().equals(partyId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Party", partyId.toString()));

        if ("SIGNED".equals(party.getSigningStatus()))
            throw new IllegalStateException("Cannot decline — you have already signed this contract");

        party.setSigningStatus("DECLINED");
        party.setDeclinedAt(Instant.now());
        party.setDeclineReason(reason);
        partyRepo.save(party);

        c.decline();
        contractRepo.save(c);
        emit(c, za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.Type.DECLINED, partyId);
        for (ContractParty p : parties) {
            revokeActiveTokens(p.getId());
            otpService.invalidate(p.getId().toString());
        }

        log.info("Party {} declined contract {} — reason: {}",
                party.getFullName(), c.getContractNumber(),
                reason != null ? reason : "(none)");

        for (var r : staffToTell(c)) {
            tell(c, r.email(), "Contract declined: " + c.getTitle(),
                    ContractEmails.declined(r.displayName(), party.getFullName(), c.getTitle(), c.getContractNumber(), reason, baseUrl), false);
        }
        // The others are told it is closed, not why: the reason was given to the people who sent the contract.
        String when = SAST_FMT.format(Instant.now());
        for (ContractParty p : parties) {
            if (p.getId().equals(partyId) || p.getEmail() == null || p.getEmail().isBlank()) continue;
            tell(c, p.getEmail(), "Signing request closed: " + c.getTitle(),
                    ContractEmails.withdrawn(p.getFullName(), c.getTitle(), c.getContractNumber(),
                            "A signer declined, so this contract will not be signed in its current form.", when), true);
        }
    }

    @Transactional
    public CommentView addCommentByToken(TenantId tenantId, UUID contractId,
                                         UUID partyId, AddCommentRequest req) {
        findActive(tenantId, contractId);
        List<ContractParty> parties = partyRepo.findByContract(contractId);

        ContractParty party = parties.stream()
                .filter(p -> p.getId().equals(partyId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Party", partyId.toString()));

        ContractComment comment = ContractComment.create(
                tenantId.getValue(), contractId, partyId,
                req.comment(), req.clauseRef(), req.isAmendmentRequest());
        comment.setAuthorName(party.getFullName());
        comment.setAuthorRole(party.getPartyRole());
        commentRepo.save(comment);

        if (req.isAmendmentRequest()) {
            log.info("Amendment requested on contractId={} by={} clause={}",
                    contractId, party.getFullName(), req.clauseRef());

            contractRepo.findActiveById(tenantId, contractId).ifPresent(c -> {
                for (var r : staffToTell(c))
                    tell(c, r.email(), "Amendment requested: " + c.getTitle(),
                            ContractEmails.amendmentRequested(r.displayName(), party.getFullName(), c.getTitle(), c.getContractNumber(),
                                    req.clauseRef(), req.comment(), baseUrl), false);
            });
        }

        return toCommentViewWithParties(comment, parties);
    }

    @Transactional
    public CommentView addCommentAsStaff(TenantId tenantId, UUID contractId,
                                         UUID postedByUserId, AddCommentRequest req) {
        findActive(tenantId, contractId);
        List<ContractParty> parties = partyRepo.findByContract(contractId);

        // partyId = null -> "posted by internal HandyFlow user", per
        // ContractComment's own existing Javadoc — this pathway already
        // existed at the entity/schema level, just had no service method or
        // controller endpoint actually using it.
        ContractComment comment = ContractComment.create(
                tenantId.getValue(), contractId, null,
                req.comment(), req.clauseRef(), req.isAmendmentRequest());
        comment.setPostedByUserId(postedByUserId);
        commentRepo.save(comment);

        if (req.isAmendmentRequest()) {
            log.info("Amendment requested (internal) on contractId={} by staff userId={} clause={}",
                    contractId, postedByUserId, req.clauseRef());

            contractRepo.findActiveById(tenantId, contractId).ifPresent(c -> {
                for (var r : staffToTell(c))
                    tell(c, r.email(), "Amendment requested: " + c.getTitle(),
                            ContractEmails.amendmentRequested(r.displayName(), "Internal Team", c.getTitle(), c.getContractNumber(),
                                    req.clauseRef(), req.comment(), baseUrl), false);
            });
        }

        return toCommentViewWithParties(comment, parties);
    }

    @Transactional(readOnly = true)
    public List<CommentView> getCommentsByToken(TenantId tenantId, UUID contractId, UUID partyId) {
        List<ContractParty> parties = partyRepo.findByContract(contractId);
        boolean belongs = parties.stream().anyMatch(p -> p.getId().equals(partyId));
        if (!belongs)
            throw new ResourceNotFoundException("Party", partyId.toString());
        return commentRepo.findByContract(contractId).stream()
                .map(c -> toCommentViewWithParties(c, parties)).toList();
    }

    // ── Signer reminders (called by ContractSignerReminderScheduler) ──────────

    /** Reminds each signer whose turn it is and who is due one (see SignerReminderRules). Returns how many were reminded. */
    @Transactional
    public int remindSigners(UUID tenantRaw, UUID contractId) {
        TenantId tenantId = TenantId.of(tenantRaw);
        Contract c = contractRepo.findForUpdate(tenantRaw, contractId).orElse(null);
        if (c == null || !"SENT".equals(c.getStatus())) return 0;
        List<ContractParty> parties = partyRepo.findByContract(contractId);
        int turn = parties.stream().filter(p -> "PENDING".equals(p.getSigningStatus()) || "SENT".equals(p.getSigningStatus()))
                .mapToInt(ContractParty::getSigningOrder).min().orElse(-1);
        if (turn < 0) return 0;
        Instant now = Instant.now();
        int n = 0;
        for (ContractParty p : parties) {
            boolean waiting = "PENDING".equals(p.getSigningStatus()) || "SENT".equals(p.getSigningStatus());
            if (!waiting || p.getSigningOrder() != turn) continue;
            if (!SignerReminderRules.due(p.getEmailSentAt(), p.getLastRemindedAt(), p.getRemindersSent(), now)) continue;
            boolean hasEmail = p.getEmail() != null && !p.getEmail().isBlank();
            boolean hasPhone = p.getPhone() != null && !p.getPhone().isBlank();
            if (!hasEmail && !hasPhone) continue;
            IssuedLink issued = issueSigningToken(tenantId, c.getId(), p.getId());
            issued.token().recordDelivery("QUEUED");
            signingTokenRepo.save(issued.token());
            if (hasEmail) {
                tell(c, p.getEmail(), "Reminder: Please sign " + c.getTitle(),
                        ContractEmails.signingInvitation(p.getFullName(), c.getTitle(), c.getContractNumber(),
                                c.getContractType().replace("_", " "), issued.url(), true), true);
            }
            if (hasPhone) {
                safeSms(p.getPhone(), "Reminder: please sign \"" + truncate(c.getTitle(), 40) + "\": " + issued.url());
            }
            p.markReminded(now);
            partyRepo.save(p);
            n++;
        }
        return n;
    }

    // ── Public PDF copy for a signer ──────────────────────────────────────────

    /** A signer may download the text they are being asked to sign. Only while it is open for signing, and only for their own link. */
    @Transactional(readOnly = true)
    public byte[] generatePdfForSigner(TenantId tenantId, UUID contractId, UUID partyId) {
        Contract c = findActive(tenantId, contractId);
        if (!"SENT".equals(c.getStatus())) throw new IllegalStateException("This contract is no longer open for signing");
        boolean belongs = partyRepo.findByContract(contractId).stream().anyMatch(p -> p.getId().equals(partyId));
        if (!belongs) throw new ResourceNotFoundException("Party", partyId.toString());
        return generatePdf(tenantId, contractId);
    }

    // ── Expiry scheduler (called by ContractExpiryScheduler) ─────────────────

    @Transactional
    public void expireContracts(TenantId tenantId) {
        contractRepo.findExpired(tenantId, za.co.handyflow.platform.contracting.domain.model.ContractClock.today()).forEach(c -> {
            c.expire();
            contractRepo.save(c);
            log.info("Contract {} expired automatically", c.getContractNumber());
        });
    }

    // ── PDF ───────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public byte[] generatePdf(TenantId tenantId, UUID contractId) {
        Contract contract = findActive(tenantId, contractId);
        if (contract.isDisposed()) throw ContractRecordsService.disposed();
        // A signed contract's PDF is the frozen executed copy once it is stored, so every download is the same document.
        if (contract.hasExecutedCopy()) return records.executedCopy(tenantId, contract);
        if (!"SIGNED".equals(contract.getStatus()) && !"TERMINATED".equals(contract.getStatus()))
            throw new IllegalStateException(
                    "PDF is only available for SIGNED or TERMINATED contracts. Status: "
                            + contract.getStatus());
        List<ContractParty> parties = partyRepo.findByContract(contractId);
        contract.setParties(parties);
        List<ContractSignature> signatures = signatureRepo.findByContract(contractId);
        return pdfGenerator.generate(contract, signatures, tenantId);
    }

    /** "CTR-2026-00012 Facilities SLA.pdf" for the download. */
    @Transactional(readOnly = true)
    public String pdfFileName(TenantId tenantId, UUID contractId) {
        return ContractPdfGenerator.fileName(findActive(tenantId, contractId));
    }

    /**
     * What anyone holding a printed or emailed copy may learn by entering its verification code: enough to see it is genuine and
     * whether it still stands, nothing more. No terms, no contact details, no identity numbers; party names are the ones printed on
     * the copy they already hold. Codes are 64-bit random-looking values; the endpoint is rate limited per address.
     */
    @Transactional(readOnly = true)
    public Optional<ContractVerificationView> verify(String typedCode) {
        String code = ContractVerification.normalise(typedCode);
        if (code == null) return Optional.empty();
        return contractRepo.findByVerifyCode(code).map(c -> {
            List<String> names = partyRepo.findByContract(c.getId()).stream()
                    .sorted(java.util.Comparator.comparingInt(ContractParty::getSigningOrder))
                    .map(p -> p.getCompanyName() != null && !p.getCompanyName().isBlank() ? p.getCompanyName() : p.getFullName())
                    .distinct().toList();
            return new ContractVerificationView(c.getContractNumber(), c.getTitle(), c.getStatus(), c.isDisposed(),
                    c.getSentAt(), c.getSignedAt(), c.getTerminatedAt(), c.getEndDate(), names,
                    c.getBodyHash(), c.getExecutedSha256(), ContractVerification.display(code));
        });
    }

    // ═══════════════════════════════════════════════════════════════════════════
    // Private helpers
    // ═══════════════════════════════════════════════════════════════════════════

    private Contract findActive(TenantId tenantId, UUID id) {
        return contractRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Contract", id.toString()));
    }

    /** Only a contract that is out for signing can be signed: not a withdrawn or declined one, not a draft, not one already signed. */
    private static void requireOpenForSigning(Contract c) {
        if (c.isWithdrawn())
            throw new IllegalStateException("This signing request was withdrawn. Nothing can be signed on it.");
        if (c.isDeclined())
            throw new IllegalStateException("A signer declined this contract, so it can no longer be signed.");
        if (!"SENT".equals(c.getStatus()))
            throw new IllegalStateException("This contract is not open for signing.");
    }

    private ContractSigningToken findValidToken(String token) {
        // FIX: was signingTokenRepo.findByToken(token) — querying the raw
        // token column directly. Now hashes the incoming token and looks it
        // up by tokenHash instead, matching what V56's migration comment
        // said should happen (and what token_hash's NOT NULL constraint was
        // added for) but never actually did until now.
        String tokenHash = signingTokenService.sha256(token);
        ContractSigningToken st = signingTokenRepo.findByTokenHash(tokenHash)
                .orElseThrow(() -> new IllegalArgumentException("Signing link not found or already used"));
        if (st.getRevokedAt() != null) {
            Contract gone = contractRepo.findById(st.getContractId()).orElse(null);
            throw new IllegalArgumentException(gone != null && gone.isWithdrawn()
                    ? "The sender has withdrawn this signing request. Nothing more is needed from you."
                    : gone != null && gone.isDeclined()
                    ? "A signer declined this contract, so it is closed. Nothing more is needed from you."
                    : "This signing link has been revoked. Ask the sender to resend.");
        }
        if (st.getUsedAt() != null)
            throw new IllegalArgumentException("This signing link has already been used.");
        return st;
    }

    /**
     * FIX §8: Enforces signing order — party N cannot request OTP until all parties
     * with a lower signingOrder have SIGNED status.
     */
    private void enforceSigningOrder(Contract c, ContractParty party) {
        int lowestUnsigned = c.getParties().stream()
                .filter(p -> !"SIGNED".equals(p.getSigningStatus())
                        && !"DECLINED".equals(p.getSigningStatus()))
                .mapToInt(ContractParty::getSigningOrder)
                .min()
                .orElse(Integer.MAX_VALUE);

        if (party.getSigningOrder() > lowestUnsigned) {
            throw new IllegalStateException(
                    "Another party (signing order " + lowestUnsigned + ") must sign before you. " +
                            "You will receive an SMS notification when it is your turn.");
        }
    }

    private void recordSignature(TenantId tenantId, UUID contractId, UUID partyId,
                                 ContractParty party, SignContractRequest req,
                                 String ipAddress, String userAgent, UUID witnessedByUserId) {
        String phone = party.getPhone() != null ? party.getPhone() : "";
        String last4 = phone.length() >= 4 ? phone.substring(phone.length() - 4) : phone;
        // FIX: hashOtp is called AFTER verify() consumed the OTP — we hash the submitted code
        // for audit purposes. The stored hash is for the audit trail, not re-verification.
        String otpHash = otpService.hashOtp(req.otpCode());

        ContractSignature sig = ContractSignature.create(tenantId, contractId, partyId,
                otpHash, last4, ipAddress, userAgent, req.signatureData(), witnessedByUserId);
        String ipSource = ClientIpContext.sourceFor(ipAddress);
        sig.recordIpSource(ipSource);
        signatureRepo.save(sig);

        party.markSigned(ipAddress, userAgent);
        if (witnessedByUserId == null && Boolean.TRUE.equals(req.consent())) party.recordConsent(Instant.now());
        party.recordSignIpSource(ipSource);
        partyRepo.save(party);
    }

    private int revokeActiveTokens(UUID partyId) {
        List<ContractSigningToken> active = signingTokenRepo.findAllActiveByPartyId(partyId);
        active.forEach(t -> {
            t.setRevokedAt(Instant.now());
            signingTokenRepo.save(t);
        });
        signingTokenRepo.flush();   // the revoke must reach the database before the new token is inserted (one active token per signer)
        return active.size();
    }

    /** A freshly issued link: the stored token record (hash only) and the full URL, which exists only in memory. */
    private record IssuedLink(ContractSigningToken token, String url) {}

    /**
     * Revokes the signer's active links and issues a new one. Only the SHA-256 hash is stored; the raw token goes to the
     * signer through email or SMS and cannot be read back from the database.
     */
    private IssuedLink issueSigningToken(TenantId tenantId, UUID contractId, UUID partyId) {
        revokeActiveTokens(partyId);
        String token = signingTokenService.generateToken(contractId, partyId, tenantId.getValue());
        Instant expiresAt = Instant.now().plusSeconds(72L * 3600);
        ContractSigningToken st = ContractSigningToken.create(
                tenantId.getValue(), contractId, partyId, token, expiresAt, currentUserOrNull());
        signingTokenRepo.save(st);
        return new IssuedLink(st, baseUrl + "/sign/" + token);
    }

    private static UUID currentUserOrNull() {
        try { return za.co.handyflow.platform.shared.TenantContext.getCurrentUserId(); }
        catch (RuntimeException e) { return null; }
    }

    /**
     * Gives the next group in signing order its link: the lowest order number that still has someone to sign. Parties sharing
     * that number are told together. Someone who already holds a working link is left alone, so this is safe to call after
     * every signature.
     */
    private void notifyNextParty(Contract c, List<ContractParty> parties) {
        parties.stream()
                .filter(p -> "PENDING".equals(p.getSigningStatus()) || "SENT".equals(p.getSigningStatus()))
                .mapToInt(ContractParty::getSigningOrder)
                .min()
                .ifPresent(order -> {
                    TenantId tenantId = TenantId.of(c.getTenantId());
                    for (ContractParty next : parties) {
                        boolean waiting = "PENDING".equals(next.getSigningStatus()) || "SENT".equals(next.getSigningStatus());
                        if (!waiting || next.getSigningOrder() != order) continue;
                        if (signingTokenRepo.findActiveByPartyId(next.getId()).isPresent()) continue;
                        deliverLink(tenantId, c, next, true);
                    }
                });
    }

    /**
     * Issues a fresh working link for one signer and sends it by email and SMS. Links are stored as hashes only, so the
     * raw link exists only here, at issue time; every message that needs a link has to come through this method.
     */
    private void deliverLink(TenantId tenantId, Contract c, ContractParty party, boolean theirTurn) {
        IssuedLink issued = issueSigningToken(tenantId, c.getId(), party.getId());
        String signUrl = issued.url();
        boolean hasEmail = party.getEmail() != null && !party.getEmail().isBlank();
        issued.token().recordDelivery(hasEmail ? "QUEUED" : "NO_CHANNEL");
        signingTokenRepo.save(issued.token());
        meter(c, za.co.handyflow.platform.contracting.domain.model.ContractUsageRules.SIGNING_REQUESTS, 1);

        if (hasEmail) {
            tell(c, party.getEmail(),
                    theirTurn ? "It's your turn to sign: " + c.getTitle() : "Action required: Please sign " + c.getTitle(),
                    theirTurn
                            ? ContractEmails.turnToSign(party.getFullName(), c.getTitle(), c.getContractNumber(), signUrl)
                            : ContractEmails.signingInvitation(party.getFullName(), c.getTitle(), c.getContractNumber(),
                                    c.getContractType().replace("_", " "), signUrl, false),
                    true);
            party.setEmailSentAt(Instant.now());
            partyRepo.save(party);
        }
        if (party.getPhone() != null && !party.getPhone().isBlank()) {
            safeSms(party.getPhone(), theirTurn
                    ? "HandyFlow: It's your turn to sign \"" + truncate(c.getTitle(), 30) + "\". Open: " + signUrl
                    : "HandyFlow: You have been invited to sign \"" + truncate(c.getTitle(), 40) + "\". Open: " + signUrl);
        }
        log.info("Signing link issued for party={} contract={} turn={}", party.getId(), c.getContractNumber(), theirTurn);
    }

    // FIX: PDF generation could theoretically throw (though generatePdf's own
    // status-gate check won't fire here since the contract is definitely
    // SIGNED/TERMINATED by the time this is called) — but this method runs
    // INSIDE the caller's transaction (signContract/signByToken/terminate),
    // not its own. An uncaught exception here would roll back a signing or
    // termination that had already genuinely succeeded, over something as
    // secondary as attaching a PDF to the notification about it — the same
    // "notification failure poisons the business transaction" class of bug
    // already fixed elsewhere this session (see safeSms). Returns null on
    // failure so callers can fall back to a plain email without an attachment
    // rather than losing the notification entirely.
    private byte[] tryGenerateContractPdf(Contract c) {
        try {
            List<ContractSignature> signatures = signatureRepo.findByContract(c.getId());
            return pdfGenerator.generate(c, signatures, TenantId.of(c.getTenantId()));
        } catch (Exception e) {
            log.error("Failed to generate PDF for contract={} — notification will be sent without attachment: {}",
                    c.getContractNumber(), e.getMessage(), e);
            return null;
        }
    }

    /** {@code pdf} is the stored executed copy, or null when it could not be stored (the notice then goes without it). */
    private void sendFullyExecutedNotifications(Contract c, byte[] storedCopy) {
        emit(c, za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.Type.EXECUTED, null);
        String signedAt = SAST_FMT.format(c.getSignedAt() != null ? c.getSignedAt() : Instant.now());

        // FIX: previously only linked back into the app ("View Signed
        // Contract") — that assumes every recipient has HandyFlow access,
        // which isn't true: external signers are frequently not tenants or
        // platform users at all, just a named party who received one signing
        // link. The PDF is now attached directly so everyone gets a durable
        // copy regardless of whether they can ever log in.
        String filename = ContractPdfGenerator.fileName(c);
        // The stored executed copy, handed over after the commit by ContractRecordsService: everyone gets exactly what is on record.
        LazyBytes pdf = new LazyBytes(() -> storedCopy);

        for (ContractParty party : c.getParties()) {
            // Email all parties
            if (party.getEmail() != null && !party.getEmail().isBlank()) {
                String subject = "Contract fully executed: " + c.getTitle();
                tellCopy(c, party.getEmail(), subject,
                        attached -> ContractEmails.executed(party.getFullName(), c.getTitle(), c.getContractNumber(), signedAt, attached, baseUrl, false),
                        true, filename, pdf);
            }
            // SMS confirmation
            if (party.getPhone() != null && !party.getPhone().isBlank()) {
                safeSms(party.getPhone(),
                        "HandyFlow: \"" + truncate(c.getTitle(), 35)
                                + "\" has been fully signed by all parties. " + signedAt);
            }
        }
        // Also notify owner
        String ownerSubject = "Contract executed: " + c.getTitle();
        for (var r : staffToTell(c)) {
            tellCopy(c, r.email(), ownerSubject,
                    attached -> ContractEmails.executed(r.displayName(), c.getTitle(), c.getContractNumber(), signedAt, attached, baseUrl, true),
                    false, filename, pdf);
        }
    }

    // NEW: previously nobody was told when a SIGNED contract was terminated
    // at all — terminate() just flipped the status and returned, with zero
    // notification to any party or the owner. Mirrors
    // sendFullyExecutedNotifications()'s structure and the same defensive
    // PDF-generation handling.
    private void sendTerminationNotifications(Contract c, String reason) {
        emit(c, za.co.handyflow.platform.contracting.events.ContractLifecycleEvent.Type.TERMINATED, null);
        String terminatedAt = SAST_FMT.format(c.getTerminatedAt() != null ? c.getTerminatedAt() : Instant.now());
        String filename = ContractPdfGenerator.fileName(c);
        // A fresh copy: it shows the termination banner, which the stored executed copy does not.
        LazyBytes pdf = new LazyBytes(() -> tryGenerateContractPdf(c));

        for (ContractParty party : c.getParties()) {
            if (party.getEmail() != null && !party.getEmail().isBlank()) {
                String subject = "Contract terminated: " + c.getTitle();
                tellCopy(c, party.getEmail(), subject,
                        attached -> ContractEmails.terminated(party.getFullName(), c.getTitle(), c.getContractNumber(), reason, terminatedAt, attached, baseUrl, false),
                        true, filename, pdf);
            }
        }

        String ownerSubject = "Contract terminated: " + c.getTitle();
        for (var r : staffToTell(c)) {
            tellCopy(c, r.email(), ownerSubject,
                    attached -> ContractEmails.terminated(r.displayName(), c.getTitle(), c.getContractNumber(), reason, terminatedAt, attached, baseUrl, true),
                    false, filename, pdf);
        }
    }

    /** The tenant's own people to tell about this contract: its creator, else the tenant's administrators. */
    private List<za.co.handyflow.platform.notifications.application.Recipient> staffToTell(Contract c) {
        TenantId t = TenantId.of(c.getTenantId());
        List<za.co.handyflow.platform.notifications.application.Recipient> creator =
                c.getCreatedBy() == null ? List.of() : staffRecipients.resolveUsers(t, List.of(c.getCreatedBy()));
        List<za.co.handyflow.platform.notifications.application.Recipient> picked = ContractNoticeRules.pick(creator, () -> staffRecipients.resolveTenantAdmins(t));
        if (picked.isEmpty()) log.warn("No one in tenant {} could be told about contract {}", c.getTenantId(), c.getContractNumber());
        return picked;
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 4) return "***";
        String last4  = phone.substring(phone.length() - 4);
        String prefix = phone.length() > 7 ? phone.substring(0, phone.length() - 7) : "";
        return (prefix.isBlank() ? "" : prefix + " ") + "***" + last4;
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max - 3) + "...";
    }

    // ── Mappers ───────────────────────────────────────────────────────────────

    private ContractResponse toContractResponse(Contract c) {
        List<PartyResponse> partyResponses = c.getParties().stream()
                .map(this::toPartyResponse).toList();
        // NEW: comments were entirely missing from this response before —
        // see ContractResponse.comments' own comment for why. Fetched here
        // rather than requiring every one of this method's several call
        // sites to separately load and pass them in.
        List<ContractParty> parties = c.getParties();
        List<CommentView> comments = commentRepo.findByContract(c.getId()).stream()
                .map(comm -> toCommentViewWithParties(comm, parties)).toList();
        return new ContractResponse(
                c.getId(), c.getContractNumber(), c.getTemplateId(), c.getTitle(), c.getContractType(),
                c.getStatus(), c.getBody(), c.getBodyHash(),
                c.getValueAmount(), c.getCurrency(),
                c.getStartDate(), c.getEndDate(), c.isAutoRenew(), c.getRenewalNoticeDays(),
                c.getNotes(), c.getSentAt(), c.getSignedAt(),
                c.getTerminatedAt(), c.getTerminationReason(),
                partyResponses, comments, c.getCreatedAt(), c.getUpdatedAt());
    }

    private ContractSummaryResponse toContractSummary(Contract c, int total, int signed, int unresolvedAmendments) {
        return new ContractSummaryResponse(
                c.getId(), c.getContractNumber(), c.getTitle(), c.getContractType(),
                c.getStatus(), c.getValueAmount(), c.getCurrency(),
                c.getStartDate(), c.getEndDate(), c.isAutoRenew(),
                signed, total, unresolvedAmendments, c.getSentAt(), c.getSignedAt(), c.getCreatedAt());
    }

    private PartyResponse toPartyResponse(ContractParty p) {
        ContractSigningToken link = signingTokenRepo.findFirstByPartyIdOrderByCreatedAtDesc(p.getId()).orElse(null);
        return new PartyResponse(p.getId(), p.getPartyType(), p.getPartyRole(),
                p.getFullName(), p.getEmail(), p.getPhone(), p.getCompanyName(),
                p.getSigningOrder(), p.getSigningStatus(), p.getSignedAt(), p.getOtpSentAt(),
                link != null ? link.getCreatedAt() : null,
                link != null ? link.getDeliveryStatus() : null,
                link != null ? link.getIssuedBy() : null);
    }

    private TemplateResponse toTemplateResponse(ContractTemplate t) {
        return new TemplateResponse(t.getId(), t.getName(), t.getContractType(),
                t.getDescription(), t.getBodyTemplate(), t.getVariables(),
                t.isSystem(), t.getCreatedAt(), t.getTemplateVersion(),
                t.getFamilyId(), t.getStatus(), legalStatus(t), t.getLegalArea(), t.getJurisdiction(),
                t.getRequiredSigningMethod(), t.getPublishedAt());
    }

    private CommentView toCommentViewWithParties(ContractComment comm, List<ContractParty> parties) {
        String name = comm.getAuthorName();
        String role = comm.getAuthorRole();
        if ((name == null || role == null) && comm.getPartyId() != null) {
            parties.stream().filter(p -> p.getId().equals(comm.getPartyId()))
                    .findFirst().ifPresent(p -> {
                        comm.setAuthorName(p.getFullName());
                        comm.setAuthorRole(p.getPartyRole());
                    });
            name = comm.getAuthorName();
            role = comm.getAuthorRole();
        }
        if (name == null) name = "HandyFlow";
        if (role == null) role = "Internal";
        return new CommentView(comm.getId(), name, role,
                comm.isAmendmentRequest(), comm.getComment(), comm.getClauseRef(),
                comm.isResolved(), comm.getCreatedAt());
    }
}