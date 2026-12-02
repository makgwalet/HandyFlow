package za.co.handyflow.platform.creative.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreFreelancer;
import za.co.handyflow.platform.creative.domain.model.CreFreelancerDocument;
import za.co.handyflow.platform.creative.domain.model.CreFreelancerEntry;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.repository.CreFreelancerDocumentRepository;
import za.co.handyflow.platform.creative.domain.repository.CreFreelancerEntryRepository;
import za.co.handyflow.platform.creative.domain.repository.CreFreelancerRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.dto.FreelancerDocumentRequest;
import za.co.handyflow.platform.creative.dto.FreelancerEntryRequest;
import za.co.handyflow.platform.creative.dto.FreelancerRequest;
import za.co.handyflow.platform.creative.dto.FreelancersResponse;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Freelancers on a job: who they are, their agreed rate, the work they did, and the documents that back it up. They are not users and cannot sign in.
 * Only approved entries count towards the job's cost, so the figure on the job is never a guess.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CreativeFreelancerService {

    private final CreFreelancerRepository freelancerRepo;
    private final CreFreelancerEntryRepository entryRepo;
    private final CreFreelancerDocumentRepository documentRepo;
    private final CreJobRepository jobRepo;
    private final FileStorageService fileStorage;
    private final AuditTrailFacade auditTrail;

    @Transactional(readOnly = true)
    public FreelancersResponse get(TenantId tenantId, UUID jobId) {
        return build(findJob(tenantId, jobId));
    }

    // ── Freelancers ─────────────────────────────────────────────────────────

    @Transactional
    public FreelancersResponse add(TenantId tenantId, UUID jobId, FreelancerRequest req, UUID userId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        Terms t = terms(req);
        CreFreelancer f = CreFreelancer.create(tenantId, jobId, t.name, t.skill, t.rateType, t.rate, t.currency, t.fx, t.notes, userId);
        freelancerRepo.save(f);
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_ADDED", "CREATIVE_JOB", jobId, null,
                Map.of("freelancerId", f.getId().toString(), "name", f.getName(), "rateType", f.getRateType(), "rate", f.getRate().toPlainString(), "currency", f.getCurrency()));
        return build(job);
    }

    @Transactional
    public FreelancersResponse update(TenantId tenantId, UUID jobId, UUID id, FreelancerRequest req) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreFreelancer f = findFreelancer(tenantId, jobId, id);
        Terms t = terms(req);
        if (!t.rateType.equals(f.getRateType()) && entryRepo.existsByFreelancerId(id)) {
            throw new HandyFlowException("This freelancer already has entries, so hourly and daily cannot be swapped. Add a new freelancer instead.",
                    HttpStatus.CONFLICT, "CREATIVE_FREELANCER_RATE_TYPE_LOCKED");
        }
        f.update(t.name, t.skill, t.rateType, t.rate, t.currency, t.fx, t.notes);
        freelancerRepo.save(f);
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_UPDATED", "CREATIVE_JOB", jobId, null,
                Map.of("freelancerId", id.toString(), "rate", f.getRate().toPlainString(), "currency", f.getCurrency()));
        return build(job);
    }

    /** Only a freelancer with no entries can be removed; one that has worked keeps the record behind the cost. */
    @Transactional
    public FreelancersResponse delete(TenantId tenantId, UUID jobId, UUID id) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreFreelancer f = findFreelancer(tenantId, jobId, id);
        if (entryRepo.existsByFreelancerId(id)) {
            throw new HandyFlowException("This freelancer has time entries, so they cannot be removed. Delete the entries first if they were added by mistake.",
                    HttpStatus.CONFLICT, "CREATIVE_FREELANCER_HAS_ENTRIES");
        }
        documentRepo.deleteAll(documentRepo.findByFreelancerIdOrderByUploadedAtAsc(id));
        freelancerRepo.delete(f);
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_REMOVED", "CREATIVE_JOB", jobId, null, Map.of("freelancerId", id.toString(), "name", f.getName()));
        return build(job);
    }

    // ── Entries ─────────────────────────────────────────────────────────────

    @Transactional
    public FreelancersResponse addEntry(TenantId tenantId, UUID jobId, UUID freelancerId, FreelancerEntryRequest req, UUID userId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreFreelancer f = findFreelancer(tenantId, jobId, freelancerId);
        checkUnits(f, req.units());
        CreFreelancerEntry e = CreFreelancerEntry.create(tenantId, freelancerId, jobId, req.workDate(), req.units(), blankToNull(req.description()),
                !Boolean.FALSE.equals(req.billable()), userId);
        entryRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_ENTRY_ADDED", "CREATIVE_JOB", jobId, null,
                Map.of("freelancerId", freelancerId.toString(), "entryId", e.getId().toString(), "units", e.getUnits().toPlainString()));
        return build(job);
    }

    @Transactional
    public FreelancersResponse updateEntry(TenantId tenantId, UUID jobId, UUID freelancerId, UUID entryId, FreelancerEntryRequest req) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreFreelancer f = findFreelancer(tenantId, jobId, freelancerId);
        CreFreelancerEntry e = findEntry(freelancerId, entryId);
        requirePending(e);
        checkUnits(f, req.units());
        e.update(req.workDate(), req.units(), blankToNull(req.description()), !Boolean.FALSE.equals(req.billable()));
        entryRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_ENTRY_UPDATED", "CREATIVE_JOB", jobId, null,
                Map.of("freelancerId", freelancerId.toString(), "entryId", entryId.toString(), "units", e.getUnits().toPlainString()));
        return build(job);
    }

    @Transactional
    public FreelancersResponse deleteEntry(TenantId tenantId, UUID jobId, UUID freelancerId, UUID entryId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        findFreelancer(tenantId, jobId, freelancerId);
        CreFreelancerEntry e = findEntry(freelancerId, entryId);
        requirePending(e);
        entryRepo.delete(e);
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_ENTRY_DELETED", "CREATIVE_JOB", jobId, null, Map.of("freelancerId", freelancerId.toString(), "entryId", entryId.toString()));
        return build(job);
    }

    /** Approving fixes the entry's cost at the freelancer's rate and exchange rate today, so a later change of rate does not change it. */
    @Transactional
    public FreelancersResponse approveEntry(TenantId tenantId, UUID jobId, UUID freelancerId, UUID entryId, UUID approver) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        CreFreelancer f = findFreelancer(tenantId, jobId, freelancerId);
        CreFreelancerEntry e = findEntry(freelancerId, entryId);
        requirePending(e);
        BigDecimal fx = CreFreelancerRules.exchange(f.getCurrency(), f.getExchangeRate());
        e.approve(approver, f.getRate(), fx);
        entryRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_ENTRY_APPROVED", "CREATIVE_JOB", jobId, null,
                Map.of("freelancerId", freelancerId.toString(), "entryId", entryId.toString(), "cost", CreFreelancerRules.cost(e.getUnits(), f.getRate(), fx).toPlainString()));
        return build(job);
    }

    /** Takes an approved entry back to pending, so it can be corrected. It stops counting towards the cost until approved again. */
    @Transactional
    public FreelancersResponse reopenEntry(TenantId tenantId, UUID jobId, UUID freelancerId, UUID entryId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        findFreelancer(tenantId, jobId, freelancerId);
        CreFreelancerEntry e = findEntry(freelancerId, entryId);
        if (!e.isApproved()) return build(job);
        e.reopen();
        entryRepo.save(e);
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_ENTRY_REOPENED", "CREATIVE_JOB", jobId, null, Map.of("freelancerId", freelancerId.toString(), "entryId", entryId.toString()));
        return build(job);
    }

    // ── Documents ───────────────────────────────────────────────────────────

    @Transactional
    public FreelancersResponse addDocument(TenantId tenantId, UUID jobId, UUID freelancerId, FreelancerDocumentRequest req, UUID userId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        findFreelancer(tenantId, jobId, freelancerId);
        if (documentRepo.findByFreelancerIdOrderByUploadedAtAsc(freelancerId).size() >= CreFreelancerRules.MAX_DOCUMENTS) {
            throw new HandyFlowException("A freelancer can have at most " + CreFreelancerRules.MAX_DOCUMENTS + " documents.", HttpStatus.CONFLICT, "CREATIVE_FREELANCER_DOCUMENT_LIMIT");
        }
        byte[] bytes = CreativeFileRules.decode(req.fileBase64());
        String problem = CreativeFileRules.problem(req.fileName(), bytes);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CREATIVE_FILE_REJECTED");
        String key;
        try {
            key = fileStorage.store("creative/" + tenantId.getValue() + "/freelancers/" + freelancerId, req.fileName(), CreativeFileRules.contentTypeFor(req.fileName()), bytes);
        } catch (java.io.IOException e) {
            log.error("Freelancer document could not be stored for freelancer={}: {}", freelancerId, e.getMessage(), e);
            throw new HandyFlowException("The file could not be saved. Try again.", HttpStatus.INTERNAL_SERVER_ERROR, "CREATIVE_FILE_STORAGE_FAILED");
        }
        CreFreelancerDocument d = CreFreelancerDocument.create(tenantId, freelancerId, req.fileName().trim(), key, bytes.length, sha256(bytes), userId);
        documentRepo.save(d);
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_DOCUMENT_ADDED", "CREATIVE_JOB", jobId, null,
                Map.of("freelancerId", freelancerId.toString(), "documentId", d.getId().toString(), "checksum", String.valueOf(d.getChecksum())));
        return build(job);
    }

    @Transactional
    public CreativeService.ProofFile documentFile(TenantId tenantId, UUID jobId, UUID freelancerId, UUID documentId) {
        findJob(tenantId, jobId);
        findFreelancer(tenantId, jobId, freelancerId);
        CreFreelancerDocument d = findDocument(freelancerId, documentId);
        byte[] bytes;
        try {
            bytes = fileStorage.retrieve(d.getStorageKey());
        } catch (java.io.IOException e) {
            log.error("Freelancer document could not be read (key={}): {}", d.getStorageKey(), e.getMessage(), e);
            throw new HandyFlowException("The file could not be read.", HttpStatus.INTERNAL_SERVER_ERROR, "CREATIVE_FILE_UNREADABLE");
        }
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_DOCUMENT_DOWNLOADED", "CREATIVE_JOB", jobId, null, Map.of("documentId", documentId.toString()));
        return new CreativeService.ProofFile(bytes, CreativeFileRules.safeContentType(d.getFileName()), d.getFileName());
    }

    /** Removes the document from the freelancer. The stored file is kept. */
    @Transactional
    public FreelancersResponse deleteDocument(TenantId tenantId, UUID jobId, UUID freelancerId, UUID documentId) {
        CreJob job = requireOpen(findJob(tenantId, jobId));
        findFreelancer(tenantId, jobId, freelancerId);
        CreFreelancerDocument d = findDocument(freelancerId, documentId);
        documentRepo.delete(d);
        auditTrail.record(tenantId, "CREATIVE_FREELANCER_DOCUMENT_REMOVED", "CREATIVE_JOB", jobId, null, Map.of("documentId", documentId.toString()));
        return build(job);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private FreelancersResponse build(CreJob job) {
        List<CreFreelancer> freelancers = freelancerRepo.findByJobIdOrderByCreatedAtAsc(job.getId());
        List<CreFreelancerEntry> all = entryRepo.findByJobIdOrderByWorkDateDescCreatedAtDesc(job.getId());
        List<FreelancersResponse.Freelancer> views = new ArrayList<>();
        BigDecimal approved = BigDecimal.ZERO, pending = BigDecimal.ZERO;
        for (CreFreelancer f : freelancers) {
            BigDecimal nowFx = CreFreelancerRules.exchange(f.getCurrency(), f.getExchangeRate());
            List<CreFreelancerEntry> mine = all.stream().filter(e -> f.getId().equals(e.getFreelancerId())).toList();
            var t = CreFreelancerRules.totals(mine.stream().map(e -> line(e, f, nowFx)).toList());
            approved = approved.add(t.approvedCost());
            pending = pending.add(t.pendingCost());
            var entries = mine.stream().map(e -> {
                var l = line(e, f, nowFx);
                return new FreelancersResponse.Entry(e.getId(), e.getWorkDate(), e.getUnits(), e.getDescription(), e.isBillable(), e.isApproved(), e.getApprovedAt(),
                        CreFreelancerRules.cost(l.units(), l.rate(), l.fx()));
            }).toList();
            var docs = documentRepo.findByFreelancerIdOrderByUploadedAtAsc(f.getId()).stream()
                    .map(d -> new FreelancersResponse.Document(d.getId(), d.getFileName(), d.getFileSize(), d.getUploadedAt())).toList();
            views.add(new FreelancersResponse.Freelancer(f.getId(), f.getName(), f.getSkill(), f.getRateType(), f.getRate(), f.getCurrency(), f.getExchangeRate(), f.getNotes(),
                    t.approvedUnits(), t.pendingUnits(), t.billableUnits(), t.nonBillableUnits(), t.approvedCost(), t.pendingCost(), entries, docs));
        }
        return new FreelancersResponse(CreCostingRules.costingOpen(job.getStatus()), approved, pending, views);
    }

    private static CreFreelancerRules.Line line(CreFreelancerEntry e, CreFreelancer f, BigDecimal nowFx) {
        return e.isApproved()
                ? new CreFreelancerRules.Line(e.getUnits(), e.isBillable(), true, e.getApprovedRate(), e.getApprovedFx())
                : new CreFreelancerRules.Line(e.getUnits(), e.isBillable(), false, f.getRate(), nowFx);
    }

    private record Terms(String name, String skill, String rateType, BigDecimal rate, String currency, BigDecimal fx, String notes) {}

    private static Terms terms(FreelancerRequest req) {
        String currency = req.currency() == null || req.currency().isBlank() ? "ZAR" : req.currency().trim().toUpperCase(java.util.Locale.ROOT);
        String rateType = req.rateType() == null ? null : req.rateType().trim().toUpperCase(java.util.Locale.ROOT);
        BigDecimal fx = "ZAR".equals(currency) ? null : req.exchangeRate();
        String problem = CreFreelancerRules.problem(req.name(), rateType, req.rate(), currency, fx);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CREATIVE_FREELANCER_INVALID");
        return new Terms(req.name().trim(), blankToNull(req.skill()), rateType, req.rate(), currency, fx, blankToNull(req.notes()));
    }

    private static void checkUnits(CreFreelancer f, BigDecimal units) {
        String problem = CreFreelancerRules.unitsProblem(f.getRateType(), units);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CREATIVE_FREELANCER_UNITS");
    }

    private static void requirePending(CreFreelancerEntry e) {
        if (e.isApproved()) {
            throw new HandyFlowException("This entry is approved. Reopen it before changing or deleting it.", HttpStatus.CONFLICT, "CREATIVE_FREELANCER_ENTRY_APPROVED");
        }
    }

    private CreJob findJob(TenantId tenantId, UUID jobId) {
        return jobRepo.findByIdAndTenantId(jobId, tenantId).filter(j -> j.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Job", jobId.toString()));
    }

    private static CreJob requireOpen(CreJob job) {
        if (!CreCostingRules.costingOpen(job.getStatus())) {
            throw new HandyFlowException("Freelancers cannot be changed on a " + job.getStatus().toLowerCase() + " job.", HttpStatus.CONFLICT, "CREATIVE_COSTING_CLOSED");
        }
        return job;
    }

    private CreFreelancer findFreelancer(TenantId tenantId, UUID jobId, UUID id) {
        return freelancerRepo.findByIdAndJobIdAndTenantId(id, jobId, tenantId).orElseThrow(() -> new ResourceNotFoundException("Freelancer", id.toString()));
    }

    private CreFreelancerEntry findEntry(UUID freelancerId, UUID entryId) {
        return entryRepo.findById(entryId).filter(e -> freelancerId.equals(e.getFreelancerId())).orElseThrow(() -> new ResourceNotFoundException("Entry", entryId.toString()));
    }

    private CreFreelancerDocument findDocument(UUID freelancerId, UUID documentId) {
        return documentRepo.findById(documentId).filter(d -> freelancerId.equals(d.getFreelancerId())).orElseThrow(() -> new ResourceNotFoundException("Document", documentId.toString()));
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static String sha256(byte[] bytes) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
