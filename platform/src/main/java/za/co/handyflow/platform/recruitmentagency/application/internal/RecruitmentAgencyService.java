package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantNumberingFacade;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Optional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

/**
 * Foundation layer only — practice profile and client portfolio CRUD.
 * Job requisitions, candidate pipeline, interviews, placement billing,
 * and client portal are separate, later services — see this module's
 * own package-info.java for the full planned layer list.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyService {

    private final RecAgencyProfileRepository profileRepo;
    private final RecAgencyClientRepository clientRepo;
    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyPlacementRepository placementRepo;
    private final RecAgencyPlacementStageHistoryRepository stageHistoryRepo;
    private final za.co.handyflow.platform.shared.TenantSequenceService sequenceService;
    private final za.co.handyflow.platform.shared.FileStorageService fileStorageService;
    private final RecAgencyInvoiceRepository invoiceRepo;
    private final RecAgencyPaymentRepository paymentRepo;
    private final za.co.handyflow.platform.shared.EmailService emailService; // confirm not already present
    private final RecPortalAccessGrantRepository portalGrantRepo;
    private final za.co.handyflow.platform.evidence.application.EvidenceFacade evidenceFacade;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    private final AccountingFacade accountingFacade;

    // Module seam step 2 (SEAM-02): skip ledger postings for a tenant without Accounting once handyflow.seams.skip
    // includes "accounting". Not final, so the constructor (and tests that call it) are unchanged.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.billing.Seams seams;
    // FIX (VAT sweep, module 2): replaces a hardcoded
    // subtotal.multiply(new BigDecimal("0.15")) fallback below for the
    // placement invoice's VAT calculation. NOTE: this module also has a
    // defaultFeePct() helper defaulting to "15.00" — that one is the
    // agency's placement-fee commission percentage, an unrelated
    // business concept that coincidentally shares the same numeral;
    // confirmed via its own doc comment and left untouched.
    private final VatRateProvider vatRateProvider;
    private final RecAgencyCvAccessLogRepository cvAccessRepo;
    private final RecAgencySubmissionGate submissionGate;
    private final RecAgencyFeeResolver feeResolver;
    private final TenantNumberingFacade numbering;

    private static final String AR_ACCOUNT_CODE      = "1100";
    private static final String REVENUE_ACCOUNT_CODE = "4000";
    private static final String VAT_ACCOUNT_CODE      = "2100";

    // ── Agency profile ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public AgencyProfileResponse getProfile(TenantId tenantId) {
        RecAgencyProfile profile = profileRepo.findByTenantId(tenantId.getValue())
                .orElseThrow(() -> new ResourceNotFoundException("AgencyProfile", tenantId.getValue().toString()));
        return toProfileResponse(profile);
    }

    @Transactional
    public AgencyProfileResponse upsertProfile(TenantId tenantId, UpdateAgencyProfileRequest req) {
        RecAgencyProfile profile = profileRepo.findByTenantId(tenantId.getValue())
                .orElseGet(() -> RecAgencyProfile.create(tenantId.getValue(), req.agencyName()));
        profile.update(req.agencyName(), req.registrationNumber(), req.email(), req.phone(),
                req.physicalAddress(), req.logoUrl(), req.defaultPlacementFeePct());
        profile.setPeaRegistrationNumber(req.peaRegistrationNumber());
        profileRepo.save(profile);
        log.info("Agency profile upserted tenant={} agencyName={}", tenantId.getValue(), req.agencyName());
        return toProfileResponse(profile);
    }

    // ── Client portfolio ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<AgencyClientResponse> getClients(TenantId tenantId, Pageable pageable) {
        BigDecimal agencyDefault = defaultFeePct(tenantId);
        return clientRepo.findAllActive(tenantId.getValue(), pageable)
                .map(c -> toClientResponse(c, agencyDefault));
    }

    @Transactional(readOnly = true)
    public AgencyClientResponse getClient(TenantId tenantId, UUID id) {
        return toClientResponse(findActiveClient(tenantId, id), defaultFeePct(tenantId));
    }

    @Transactional
    public AgencyClientResponse createClient(TenantId tenantId, CreateAgencyClientRequest req) {
        RecAgencyClient client = RecAgencyClient.create(tenantId.getValue(), req.tradingName(),
                req.registrationNumber(), req.industry(), req.placementFeePct(),
                req.guaranteePeriodDays(), req.contactName(), req.contactEmail(), req.contactPhone());
        clientRepo.save(client);
        log.info("Recruitment agency client created tenant={} client={}", tenantId.getValue(), req.tradingName());
        return toClientResponse(client, defaultFeePct(tenantId));
    }

    @Transactional
    public AgencyClientResponse updateClient(TenantId tenantId, UUID id, CreateAgencyClientRequest req) {
        RecAgencyClient client = findActiveClient(tenantId, id);
        client.update(req.tradingName(), req.industry(), req.placementFeePct(),
                req.guaranteePeriodDays(), req.contactName(), req.contactEmail(),
                req.contactPhone(), null);
        clientRepo.save(client);
        return toClientResponse(client, defaultFeePct(tenantId));
    }

    @Transactional
    public AgencyClientResponse deactivateClient(TenantId tenantId, UUID id) {
        RecAgencyClient client = findActiveClient(tenantId, id);
        if ("INACTIVE".equals(client.getStatus())) {
            throw new HandyFlowException("Client is already inactive", HttpStatus.BAD_REQUEST, "ALREADY_INACTIVE");
        }
        client.deactivate();
        clientRepo.save(client);
        log.info("Recruitment agency client deactivated tenant={} client={}", tenantId.getValue(), id);
        return toClientResponse(client, defaultFeePct(tenantId));
    }

    @Transactional
    public AgencyClientResponse reactivateClient(TenantId tenantId, UUID id) {
        RecAgencyClient client = findActiveClient(tenantId, id);
        client.reactivate();
        clientRepo.save(client);
        return toClientResponse(client, defaultFeePct(tenantId));
    }

    @Transactional
    public void deleteClient(TenantId tenantId, UUID id) {
        RecAgencyClient client = findActiveClient(tenantId, id);
        client.softDelete();
        clientRepo.save(client);
        log.info("Recruitment agency client deleted tenant={} client={}", tenantId.getValue(), id);
    }

    @Transactional
    public RequisitionResponse createRequisition(TenantId tenantId, CreateRequisitionRequest req) {
        rejectUnlawfulWording(req.title(), req.description());
        RecAgencyClient client = findActiveClient(tenantId, req.clientId());
        String number = "REQ" + String.format("%04d",
                sequenceService.nextValue(tenantId, "RECRUITMENTAGENCY_REQUISITION"));
        RecAgencyRequisition requisition = RecAgencyRequisition.create(tenantId.getValue(), client.getId(),
                number, req.title(), req.description(), req.salaryMin(), req.salaryMax(),
                req.location(), req.employmentType(), req.targetStartDate());
        requisitionRepo.save(requisition);
        log.info("Requisition created tenant={} client={} title={}", tenantId.getValue(), client.getTradingName(), req.title());
        return toRequisitionResponse(requisition, client.getTradingName());
    }

    /**
     * Opens the replacement search owed to a client after a placement failed its guarantee: a new role like the original, marked as the
     * replacement so a candidate placed on it carries no fee. One replacement per failed placement.
     */
    @Transactional
    public RequisitionResponse openReplacementSearch(TenantId tenantId, UUID placementId, UUID changedBy) {
        RecAgencyPlacement failed = findPlacement(tenantId, placementId);
        if (!"FAILED_GUARANTEE".equals(failed.getStage())) {
            throw new HandyFlowException("A replacement search can only be opened for a placement that failed its guarantee, and this one is "
                    + failed.getStage(), HttpStatus.CONFLICT, "NOT_FAILED_GUARANTEE");
        }
        if (requisitionRepo.findReplacementFor(tenantId.getValue(), placementId).isPresent()) {
            throw new HandyFlowException("A replacement search is already open for this placement", HttpStatus.CONFLICT, "REPLACEMENT_EXISTS");
        }
        RecAgencyRequisition original = requisitionRepo.findByTenantAndId(tenantId.getValue(), failed.getRequisitionId())
                .orElseThrow(() -> new ResourceNotFoundException("Requisition", failed.getRequisitionId().toString()));
        RecAgencyClient client = findActiveClient(tenantId, failed.getClientId());
        String number = "REQ" + String.format("%04d", sequenceService.nextValue(tenantId, "RECRUITMENTAGENCY_REQUISITION"));
        RecAgencyRequisition replacement = RecAgencyRequisition.create(tenantId.getValue(), client.getId(), number,
                original.getTitle() + " (replacement)", original.getDescription(), original.getSalaryMin(), original.getSalaryMax(),
                original.getLocation(), original.getEmploymentType(), null);
        replacement.markAsReplacementFor(placementId);
        requisitionRepo.save(replacement);
        log.info("Replacement search {} opened for placement={} tenant={}", number, placementId, tenantId.getValue());
        return toRequisitionResponse(replacement, client.getTradingName());
    }

    @Transactional(readOnly = true)
    public List<RequisitionResponse> getRequisitionsForClient(TenantId tenantId, UUID clientId) {
        RecAgencyClient client = findActiveClient(tenantId, clientId);
        return requisitionRepo.findByClient(clientId).stream()
                .map(r -> toRequisitionResponse(r, client.getTradingName()))
                .toList();
    }

    @Transactional(readOnly = true)
    public RequisitionResponse getRequisition(TenantId tenantId, UUID id) {
        RecAgencyRequisition r = findRequisition(tenantId, id);
        String clientName = clientRepo.findActiveById(tenantId.getValue(), r.getClientId())
                .map(RecAgencyClient::getTradingName).orElse("Unknown");
        return toRequisitionResponse(r, clientName);
    }

    @Transactional
    public RequisitionResponse cancelRequisition(TenantId tenantId, UUID id) {
        RecAgencyRequisition r = findRequisition(tenantId, id);
        r.cancel();
        requisitionRepo.save(r);
        String clientName = clientRepo.findActiveById(tenantId.getValue(), r.getClientId())
                .map(RecAgencyClient::getTradingName).orElse("Unknown");
        return toRequisitionResponse(r, clientName);
    }

    @Transactional
    public CandidateResponse createCandidate(TenantId tenantId, CreateCandidateRequest req) {
        RecAgencyCandidate candidate = RecAgencyCandidate.create(tenantId.getValue(), req.fullName(),
                req.email(), req.phone(), req.currentTitle(), req.currentEmployer(),
                req.skills(), req.source());
        candidateRepo.save(candidate);
        log.info("Candidate added tenant={} name={}", tenantId.getValue(), req.fullName());
        return toCandidateResponse(candidate);
    }

    /** The views of the candidate pool, in the order the screen shows them. */
    public static final java.util.List<String> POOL_VIEWS = java.util.List.of("AVAILABLE", "IN_PROCESS", "PLACED", "DNC", "ALL");

    /** Page size is capped so one request can never pull the whole pool. */
    @Transactional(readOnly = true)
    public Page<CandidateResponse> searchCandidatePool(TenantId tenantId, String view, String sort, int page, int size,
                                                       za.co.handyflow.platform.recruitmentagency.dto.CandidatePoolFilter filter) {
        var f = filter.cleaned();
        org.springframework.data.domain.Sort order = switch (sort == null ? "recent" : sort) {
            case "name" -> org.springframework.data.domain.Sort.by("fullName").ascending();
            case "experience" -> org.springframework.data.domain.Sort.by(
                    org.springframework.data.domain.Sort.Order.desc("yearsExperience").nullsLast(),
                    org.springframework.data.domain.Sort.Order.asc("fullName"));
            case "added" -> org.springframework.data.domain.Sort.by("createdAt").descending();
            case "recent" -> org.springframework.data.domain.Sort.by("updatedAt").descending();
            default -> throw new IllegalArgumentException("Unknown sort: " + sort);
        };
        Pageable pageable = org.springframework.data.domain.PageRequest.of(Math.max(page, 0),
                Math.min(Math.max(size, 1), 100), order);
        return candidateRepo.searchView(tenantId.getValue(), f.search(), normaliseView(view), f.city(), f.province(), f.notice(),
                f.workAuth(), f.minYears(), f.hasCv(), f.keyA(), f.keyB(), f.keyC(), pageable).map(this::toCandidateResponse);
    }

    /** How many candidates each view holds for the current search — drives the numbers on the tabs. */
    @Transactional(readOnly = true)
    public java.util.Map<String, Long> candidatePoolCounts(TenantId tenantId,
                                                           za.co.handyflow.platform.recruitmentagency.dto.CandidatePoolFilter filter) {
        var f = filter.cleaned();
        java.util.Map<String, Long> counts = new java.util.LinkedHashMap<>();
        for (String v : POOL_VIEWS) {
            counts.put(v, candidateRepo.countView(tenantId.getValue(), f.search(), v, f.city(), f.province(), f.notice(),
                    f.workAuth(), f.minYears(), f.hasCv(), f.keyA(), f.keyB(), f.keyC()));
        }
        return counts;
    }

    private static String normaliseView(String view) {
        String v = view == null ? "AVAILABLE" : view.trim().toUpperCase();
        if (!POOL_VIEWS.contains(v)) throw new IllegalArgumentException("Unknown view: " + view);
        return v;
    }

    @Transactional(readOnly = true)
    public Page<CandidateResponse> searchCandidates(TenantId tenantId, String search, Pageable pageable) {
        return candidateRepo.search(tenantId.getValue(), search, pageable).map(this::toCandidateResponse);
    }

    /**
     * Same upload pattern already proven in
     * payrollbureau.PayrollBureauService.uploadDocument() — ownership
     * check before the storage write, tenant-scoped storage path.
     */
    @Transactional
    public CandidateResponse uploadCv(TenantId tenantId, UUID candidateId,
                                      org.springframework.web.multipart.MultipartFile file,
                                      UUID uploadedBy, String uploadedByName) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("A file is required");
        }
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenantId.getValue(), candidateId)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", candidateId.toString()));

        // NEW: Gate 0 — goes through EvidenceFacade now instead of
        // calling FileStorageService directly. Same hashing/size-limit/
        // storage behavior Expenses already proved end-to-end; this is
        // the second real consumer, not a reimplementation.
        za.co.handyflow.platform.evidence.dto.EvidenceResponse evidence = evidenceFacade.attach(
                tenantId, file, "CV", "recruitmentagency", "Candidate", candidateId,
               null, uploadedBy, uploadedByName);
        candidate.attachCvEvidence(evidence.id(), evidence.fileName());
        candidateRepo.save(candidate);
        cvAccessRepo.save(RecAgencyCvAccessLog.record(tenantId.getValue(), candidateId, "UPLOADED", uploadedBy, uploadedByName));
        log.info("CV uploaded candidate={} tenant={}", candidateId, tenantId.getValue());
        return toCandidateResponse(candidate);
    }

    /**
     * Opens a candidate's CV and leaves a line in the access trail. Uses the module-scoped Evidence download, so a CV id can only reach
     * files this module attached to a candidate (the unscoped download lets any module read any other module's files by id). The file
     * name and type are the real ones, not a fixed "cv.pdf". Not read-only because it writes the trail.
     */
    @Transactional
    public CvDownload downloadCv(TenantId tenantId, UUID candidateId, UUID userId, String userName) {
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenantId.getValue(), candidateId)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", candidateId.toString()));

        CvDownload cv;
        if (candidate.getCvEvidenceId() != null) {
            var file = evidenceFacade.downloadScoped(tenantId, "recruitmentagency", "Candidate", candidate.getCvEvidenceId());
            cv = new CvDownload(file.content(), file.fileName(), file.contentType());
        } else if (candidate.getCvStorageKey() != null) {
            // Legacy CVs stored before Evidence was used.
            try {
                String name = candidate.getCvFileName() != null ? candidate.getCvFileName() : "cv";
                String type = java.net.URLConnection.guessContentTypeFromName(name);
                cv = new CvDownload(fileStorageService.retrieve(candidate.getCvStorageKey()), name,
                        type != null ? type : "application/octet-stream");
            } catch (java.io.IOException e) {
                log.error("Failed to retrieve CV for candidate={}: {}", candidateId, e.getMessage(), e);
                throw new RuntimeException("Failed to retrieve CV", e);
            }
        } else {
            throw new ResourceNotFoundException("CV", candidateId.toString());
        }
        cvAccessRepo.save(RecAgencyCvAccessLog.record(tenantId.getValue(), candidateId, "DOWNLOADED", userId, userName));
        return cv;
    }

    @Transactional(readOnly = true)
    public List<CvAccessResponse> getCvAccess(TenantId tenantId, UUID candidateId) {
        candidateRepo.findByTenantAndId(tenantId.getValue(), candidateId)
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", candidateId.toString()));
        return cvAccessRepo.findForCandidate(tenantId.getValue(), candidateId).stream()
                .map(l -> new CvAccessResponse(l.getAction(), l.getUserName(), l.getCreatedAt()))
                .toList();
    }

    @Transactional
    public PlacementResponse submitCandidate(TenantId tenantId, UUID requisitionId, SubmitCandidateRequest req, UUID submittedBy) {
        RecAgencyRequisition requisition = findRequisition(tenantId, requisitionId);
        if (!"OPEN".equals(requisition.getStatus())) {
            throw new HandyFlowException("Can only submit candidates to an OPEN requisition — this one is "
                    + requisition.getStatus(), HttpStatus.BAD_REQUEST, "REQUISITION_NOT_OPEN");
        }
        RecAgencyCandidate candidate = candidateRepo.findByTenantAndId(tenantId.getValue(), req.candidateId())
                .orElseThrow(() -> new ResourceNotFoundException("Candidate", req.candidateId().toString()));
        if (placementRepo.existsByRequisitionIdAndCandidateId(requisitionId, req.candidateId())) {
            throw new HandyFlowException("This candidate has already been submitted to this requisition",
                    HttpStatus.CONFLICT, "ALREADY_SUBMITTED");
        }

        if ("DO_NOT_CONTACT".equals(candidate.getStatus())) {
            throw new HandyFlowException("This candidate is marked do-not-contact and cannot be submitted",
                    HttpStatus.CONFLICT, "CANDIDATE_DO_NOT_CONTACT");
        }
        // The agency's own settings decide whether consent and an agreement must be on file; what is on file is kept on the placement.
        RecAgencySubmissionGate.Evidence evidence = submissionGate.assess(tenantId.getValue(), candidate.getId(), requisition.getClientId());

        RecAgencyPlacement placement = RecAgencyPlacement.create(tenantId.getValue(), requisitionId,
                req.candidateId(), requisition.getClientId());
        placement.recordSubmissionEvidence(evidence.consentId(), evidence.agreementId(), candidate.getCvEvidenceId(), submittedBy);
        placementRepo.save(placement);
        stageHistoryRepo.save(RecAgencyPlacementStageHistory.record(
                placement.getId(), null, "SUBMITTED", "Initial submission", submittedBy));

        log.info("Candidate={} submitted to requisition={} tenant={}",
                candidate.getFullName(), requisition.getRequisitionNumber(), tenantId.getValue());
        return toPlacementResponse(placement, requisition.getTitle(), candidate.getFullName());
    }

    @Transactional
    public PlacementResponse advanceStage(TenantId tenantId, UUID placementId, AdvanceStageRequest req, UUID changedBy) {
        RecAgencyPlacement placement = placementRepo.findByTenantAndIdForUpdate(tenantId.getValue(), placementId)
                .orElseThrow(() -> new ResourceNotFoundException("Placement", placementId.toString()));
        String fromStage = placement.getStage();
        String toStage = RecAgencyPlacementRules.checkAdvance(fromStage, req.toStage());
        placement.moveToStage(toStage, req.notes());
        placementRepo.save(placement);
        stageHistoryRepo.save(RecAgencyPlacementStageHistory.record(
                placementId, fromStage, toStage, req.notes(), changedBy));

        RecAgencyRequisition requisition = requisitionRepo.findById(placement.getRequisitionId()).orElseThrow();
        RecAgencyCandidate candidate = candidateRepo.findById(placement.getCandidateId()).orElseThrow();
        return toPlacementResponse(placement, requisition.getTitle(), candidate.getFullName());
    }

    /**
     * Marks PLACED — computes the placement fee from the offered salary
     * and the effective fee percentage (client override, or agency
     * default), and sets the guarantee-period end date from the
     * client's configured guaranteePeriodDays. Also marks the
     * requisition FILLED and the candidate PLACED, and closes out every
     * OTHER open placement for the same requisition as WITHDRAWN — once
     * one candidate is placed, the requisition is filled, and any other
     * candidates still in the pipeline for it are no longer live.
     */
    @Transactional
    public PlacementResponse markPlaced(TenantId tenantId, UUID placementId, MarkPlacedRequest req, UUID changedBy) {
        // Lock the placement first so two people pressing Mark placed together are handled one after the other.
        RecAgencyPlacement placement = placementRepo.findByTenantAndIdForUpdate(tenantId.getValue(), placementId)
                .orElseThrow(() -> new ResourceNotFoundException("Placement", placementId.toString()));
        RecAgencyPlacementRules.checkMarkPlaced(placement.getStage());
        RecAgencyClient client = clientRepo.findActiveById(tenantId.getValue(), placement.getClientId())
                .orElseThrow(() -> new ResourceNotFoundException("AgencyClient", placement.getClientId().toString()));
        RecAgencyRequisition openCheck = requisitionRepo.findByTenantAndId(tenantId.getValue(), placement.getRequisitionId())
                .orElseThrow(() -> new ResourceNotFoundException("Requisition", placement.getRequisitionId().toString()));
        if (!"OPEN".equals(openCheck.getStatus()) && !"ON_HOLD".equals(openCheck.getStatus())) {
            throw new HandyFlowException("This role is " + openCheck.getStatus() + ", so a candidate cannot be placed on it",
                    HttpStatus.CONFLICT, "REQUISITION_NOT_OPEN");
        }
        // Fee and guarantee: the client's agreement in force, else the client's own override, else the agency default.
        RecAgencyFeeRules.Resolved fee = feeResolver.resolve(tenantId.getValue(), client, defaultFeePct(tenantId));
        // A role opened to replace a failed placement is filled at no fee.
        if (openCheck.getReplacementForPlacementId() != null) fee = RecAgencyFeeRules.replacement(fee.guaranteeDays());

        String fromStage = placement.getStage();
        placement.markPlaced(req.offeredSalary(), fee.pct(), fee.guaranteeDays(), fee.source(), fee.agreementId());
        placementRepo.save(placement);
        stageHistoryRepo.save(RecAgencyPlacementStageHistory.record(
                placementId, fromStage, "PLACED",
                "Offered salary " + req.offeredSalary() + ", fee " + fee.pct() + "% (" + fee.source() + ")", changedBy));

        RecAgencyRequisition requisition = requisitionRepo.findById(placement.getRequisitionId()).orElseThrow();
        requisition.markFilled();
        requisitionRepo.save(requisition);

        RecAgencyCandidate candidate = candidateRepo.findById(placement.getCandidateId()).orElseThrow();
        candidate.markPlaced();
        candidateRepo.save(candidate);

        // Withdraw every other still-open placement for this requisition
        for (RecAgencyPlacement other : placementRepo.findByRequisition(requisition.getId())) {
            if (!other.getId().equals(placementId) && !other.isTerminal()) {
                String otherFrom = other.getStage();
                other.moveToStage("WITHDRAWN", "Requisition filled by another candidate");
                placementRepo.save(other);
                stageHistoryRepo.save(RecAgencyPlacementStageHistory.record(
                        other.getId(), otherFrom, "WITHDRAWN", "Requisition filled by another candidate", changedBy));
            }
        }

        log.info("Placement confirmed candidate={} requisition={} fee={} tenant={}",
                candidate.getFullName(), requisition.getRequisitionNumber(),
                placement.getPlacementFeeAmount(), tenantId.getValue());
        return toPlacementResponse(placement, requisition.getTitle(), candidate.getFullName());
    }

    @Transactional(readOnly = true)
    public List<PlacementResponse> getPlacementsForRequisition(TenantId tenantId, UUID requisitionId) {
        RecAgencyRequisition requisition = findRequisition(tenantId, requisitionId);
        return placementRepo.findByRequisition(requisitionId).stream()
                .map(p -> {
                    RecAgencyCandidate c = candidateRepo.findById(p.getCandidateId()).orElseThrow();
                    return toPlacementResponse(p, requisition.getTitle(), c.getFullName());
                })
                .toList();
    }

    @Transactional(readOnly = true)
    public List<StageHistoryResponse> getStageHistory(TenantId tenantId, UUID placementId) {
        findPlacement(tenantId, placementId); // ownership check
        return stageHistoryRepo.findByPlacement(placementId).stream()
                .map(h -> new StageHistoryResponse(h.getId(), h.getFromStage(), h.getToStage(), h.getNotes(), h.getChangedAt()))
                .toList();
    }

    /**
     * Generates an invoice FROM a PLACED placement — requires PLACED,
     * not any earlier stage, same "don't bill ahead of the real event"
     * discipline as payrollbureau's generateFeeNote() requiring a
     * PROCESSED pay run. One invoice per placement, enforced by the
     * database's own unique constraint on placement_id, not just
     * checked here — but checked here too, for a clean 409 instead of
     * a raw constraint-violation exception reaching the client.
     */
    @Transactional
    public AgencyInvoiceResponse generateInvoice(TenantId tenantId, UUID placementId, CreateAgencyInvoiceRequest req) {
        RecAgencyPlacement placement = findPlacement(tenantId, placementId);
        if (!"PLACED".equals(placement.getStage())) {
            throw new HandyFlowException("Can only invoice a PLACED placement — this one is "
                    + placement.getStage(), HttpStatus.BAD_REQUEST, "NOT_PLACED");
        }
        if (invoiceRepo.existsByPlacementId(placementId)) {
            throw new HandyFlowException("This placement has already been invoiced",
                    HttpStatus.CONFLICT, "ALREADY_INVOICED");
        }

        RecAgencyRequisition requisition = requisitionRepo.findById(placement.getRequisitionId()).orElseThrow();
        RecAgencyCandidate candidate = candidateRepo.findById(placement.getCandidateId()).orElseThrow();

        BigDecimal subtotal = placement.getPlacementFeeAmount();
        if (subtotal == null || subtotal.signum() <= 0) {
            throw new HandyFlowException("This placement carries no fee (for example a free replacement), so there is nothing to invoice",
                    HttpStatus.BAD_REQUEST, "NO_FEE");
        }
        BigDecimal vatAmount = req.includeVat()
                ? subtotal.multiply(vatRateProvider.rateFraction()).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        String invoiceNumber = nextInvoiceNumber(tenantId);

        String description = "Placement fee — " + candidate.getFullName() + " for " + requisition.getTitle();

        // The invoice falls due on the date chosen, else on the payment terms of the client's agreement, else in 30 days.
        LocalDate dueDate = RecAgencyFeeRules.dueDate(req.invoiceDate(), req.dueDate(),
                req.dueDate() == null ? feeResolver.paymentTermsDays(tenantId.getValue(), placement.getClientId(), req.invoiceDate()) : null);

        RecAgencyInvoice invoice = RecAgencyInvoice.create(tenantId.getValue(), placement.getClientId(),
                placementId, invoiceNumber, description, req.invoiceDate(), dueDate, subtotal, vatAmount);
        invoiceRepo.save(invoice);

        postInvoiceRevenueJournal(tenantId, invoice, subtotal, vatAmount);

        log.info("Generated recruitment agency invoice={} client={} placement={} amount={}",
                invoiceNumber, placement.getClientId(), placementId, invoice.getTotal());
        return toInvoiceResponse(invoice);
    }

    /** One series for the whole agency (V1550). Each client had its own before, so two clients both got RAI00001 from the same seller. */
    private String nextInvoiceNumber(TenantId tenantId) { return numbering.next(tenantId, "RECRUITMENTAGENCY_INVOICE", "RAI"); }

    /**
     * Creates the invoice for a batch of approved temp hours. The caller (the temp service) has already chosen and locked the weeks and
     * worked out the subtotal; this numbers the invoice, adds VAT, sets the due date and posts the revenue like any other invoice.
     */
    @Transactional
    public AgencyInvoiceResponse issueTempInvoice(TenantId tenantId, UUID clientId, String description, BigDecimal subtotal,
                                                  LocalDate invoiceDate, LocalDate dueDate, boolean includeVat) {
        clientRepo.findActiveById(tenantId.getValue(), clientId)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyClient", clientId.toString()));
        if (subtotal == null || subtotal.signum() <= 0) throw new IllegalArgumentException("There is nothing to invoice");
        BigDecimal vatAmount = includeVat
                ? subtotal.multiply(vatRateProvider.rateFraction()).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        String invoiceNumber = nextInvoiceNumber(tenantId);
        LocalDate due = RecAgencyFeeRules.dueDate(invoiceDate, dueDate,
                dueDate == null ? feeResolver.paymentTermsDays(tenantId.getValue(), clientId, invoiceDate) : null);
        RecAgencyInvoice invoice = RecAgencyInvoice.createTemp(tenantId.getValue(), clientId, invoiceNumber, description, invoiceDate, due, subtotal, vatAmount);
        invoiceRepo.save(invoice);
        postInvoiceRevenueJournal(tenantId, invoice, subtotal, vatAmount);
        log.info("Generated temp staffing invoice={} client={} amount={}", invoiceNumber, clientId, invoice.getTotal());
        return toInvoiceResponse(invoice);
    }

    @Transactional
    public AgencyInvoiceResponse sendInvoice(TenantId tenantId, UUID invoiceId) {
        RecAgencyInvoice invoice = invoiceRepo.findByTenantAndId(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyInvoice", invoiceId.toString()));
        RecAgencyClient client = clientRepo.findActiveById(tenantId.getValue(), invoice.getClientId())
                .orElseThrow(() -> new ResourceNotFoundException("AgencyClient", invoice.getClientId().toString()));

        invoice.markSent();
        invoiceRepo.save(invoice);

        if (client.getContactEmail() != null) {
            // Reuses the same feeNote()-shaped email template already
            // established for the sibling Payroll Bureau module —
            // same "invoice number, amount, due date" shape, no reason
            // for a third near-identical template.
            emailService.send(client.getContactEmail(),
                    "Invoice " + invoice.getInvoiceNumber(),
                    za.co.handyflow.platform.shared.EmailTemplates.feeNote(
                            client.getTradingName(), invoice.getInvoiceNumber(),
                            invoice.getTotal().toPlainString(), invoice.getDueDate().toString()));
        }
        return toInvoiceResponse(invoice);
    }

    /**
     * Records a payment. The invoice row is locked first, so two payments on one invoice are handled one after the other and the
     * balance each sees is the real one. Then, in order: a repeat of an idempotency key already used returns the first result; the
     * invoice must be sent, not paid, not waiting for a credit note, and the amount must not exceed the balance. The ledger entry is
     * keyed on the payment's own id, so a retry from the Accounting queue is safe.
     */
    @Transactional
    public AgencyInvoiceResponse recordPayment(TenantId tenantId, UUID invoiceId,
                                               RecordAgencyPaymentRequest req, UUID userId, String userName) {
        RecAgencyInvoice invoice = invoiceRepo.findByTenantAndIdForUpdate(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyInvoice", invoiceId.toString()));

        String key = req.idempotencyKey() == null || req.idempotencyKey().isBlank() ? null : req.idempotencyKey().trim();
        if (key != null) {
            Optional<RecAgencyPayment> earlier = paymentRepo.findByTenantAndIdempotencyKey(tenantId.getValue(), key);
            if (earlier.isPresent()) {
                if (!earlier.get().getInvoiceId().equals(invoiceId)) {
                    throw new HandyFlowException("That payment key was already used for a different invoice",
                            HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_REUSED");
                }
                log.info("Repeated payment request ignored invoice={} key={}", invoice.getInvoiceNumber(), key);
                return toInvoiceResponse(invoice);
            }
        }

        RecAgencyPaymentRules.check(invoice.getStatus(), invoice.isCreditNoteRequired(), invoice.balance(), req.amount());

        RecAgencyPayment payment = RecAgencyPayment.create(tenantId.getValue(), invoiceId, req.amount(),
                req.paidDate(), req.method(), req.reference(), userId, userName, key);
        paymentRepo.save(payment);

        invoice.recordPayment(req.amount());
        invoiceRepo.save(invoice);

        postPaymentJournal(tenantId, invoice, payment.getId(), req.amount(), req.bankAccountId());

        log.info("Recorded payment={} against recruitment agency invoice={} newStatus={}",
                req.amount(), invoice.getInvoiceNumber(), invoice.getStatus());
        return toInvoiceResponse(invoice);
    }

    @Transactional(readOnly = true)
    public Page<AgencyInvoiceResponse> getInvoices(TenantId tenantId, UUID clientId, Pageable pageable) {
        findActiveClient(tenantId, clientId); // ownership check
        return invoiceRepo.findByClient(clientId, pageable).map(this::toInvoiceResponse);
    }


    /**
     * Reports a guarantee-period failure — the candidate left before
     * the guarantee window elapsed. Transitions the placement to
     * FAILED_GUARANTEE and, if an invoice already exists for it, flags
     * that invoice as needing a credit note rather than generating one
     * automatically — actually producing a credit note (its own PDF,
     * its own accounting treatment) is real, separate work, not
     * something to fake with a status flag alone. If no invoice exists
     * yet (candidate left before billing caught up), nothing further
     * needs flagging — the placement staying FAILED_GUARANTEE is
     * sufficient to prevent generateInvoice() ever being called on it,
     * since that method requires PLACED, not FAILED_GUARANTEE.
     */
    @Transactional
    public PlacementResponse failGuarantee(TenantId tenantId, UUID placementId, String reason, UUID changedBy) {
        RecAgencyPlacement placement = placementRepo.findByTenantAndIdForUpdate(tenantId.getValue(), placementId)
                .orElseThrow(() -> new ResourceNotFoundException("Placement", placementId.toString()));
        String fromStage = placement.getStage();
        RecAgencyPlacementRules.checkFailGuarantee(fromStage);
        placement.failGuarantee(reason);
        placementRepo.save(placement);
        stageHistoryRepo.save(RecAgencyPlacementStageHistory.record(
                placementId, fromStage, "FAILED_GUARANTEE", reason, changedBy));

        invoiceRepo.findByTenantAndPlacementId(tenantId.getValue(), placementId)
                .ifPresent(invoice -> {
                    invoice.flagForCreditNote("Guarantee period failure: " + reason);
                    invoiceRepo.save(invoice);
                    log.warn("[RecruitmentAgency] Invoice={} flagged for credit note — placement={} failed guarantee",
                            invoice.getInvoiceNumber(), placementId);
                });

        RecAgencyRequisition requisition = requisitionRepo.findById(placement.getRequisitionId()).orElseThrow();
        RecAgencyCandidate candidate = candidateRepo.findById(placement.getCandidateId()).orElseThrow();
        log.info("[RecruitmentAgency] Guarantee failure recorded placement={} candidate={} reason={}",
                placementId, candidate.getFullName(), reason);
        return toPlacementResponse(placement, requisition.getTitle(), candidate.getFullName());
    }

    @Transactional
    public PortalAccessGrantResponse invitePortalUser(TenantId tenantId, UUID clientId, String email, UUID invitedBy) {
        RecAgencyClient client = findActiveClient(tenantId, clientId);

        boolean alreadyGranted = portalGrantRepo.findByTenantAndClient(tenantId.getValue(), clientId).stream()
                .anyMatch(g -> g.getInviteEmail().equalsIgnoreCase(email) && !"REVOKED".equals(g.getStatus()));
        if (alreadyGranted) {
            throw new HandyFlowException("This email already has a pending or active invite for this client",
                    HttpStatus.CONFLICT, "ALREADY_INVITED");
        }

        RecPortalAccessGrant grant = RecPortalAccessGrant.createInvite(tenantId.getValue(), clientId, email, invitedBy);
        portalGrantRepo.save(grant);

        emailService.send(email, client.getTradingName() + " has invited you to their recruitment portal",
                za.co.handyflow.platform.shared.EmailTemplates.portalInvite(
                        client.getTradingName(), "Recruitment Agency",
                        frontendUrl + "/recruitment-agency/portal/auth/accept-invite?token=" + grant.getInviteToken()));

        log.info("Recruitment agency portal invite sent: {} -> client={}", email, clientId);
        return toGrantResponse(grant);
    }

    @Transactional(readOnly = true)
    public List<PortalAccessGrantResponse> getPortalAccessGrants(TenantId tenantId, UUID clientId) {
        findActiveClient(tenantId, clientId);
        return portalGrantRepo.findByTenantAndClient(tenantId.getValue(), clientId).stream()
                .map(this::toGrantResponse).toList();
    }

    @Transactional
    public PortalAccessGrantResponse revokePortalAccess(TenantId tenantId, UUID clientId, UUID grantId, UUID revokedBy) {
        RecPortalAccessGrant grant = portalGrantRepo.findByTenantIdAndId(tenantId.getValue(), grantId)
                .orElseThrow(() -> new ResourceNotFoundException("PortalAccessGrant", grantId.toString()));
        if (!grant.getClientId().equals(clientId)) {
            throw new ResourceNotFoundException("PortalAccessGrant", grantId.toString());
        }
        grant.revoke(revokedBy);
        portalGrantRepo.save(grant);
        return toGrantResponse(grant);
    }

    @Transactional
    public RequisitionResponse updateRequisition(TenantId tenantId, UUID id, UpdateRequisitionRequest req) {
        rejectUnlawfulWording(req.title(), req.description());
        RecAgencyRequisition r = findRequisition(tenantId, id);
        r.update(req.title(), req.description(), req.salaryMin(), req.salaryMax(),
                req.location(), req.employmentType(), req.targetStartDate(), req.notes());
        requisitionRepo.save(r);
        String clientName = clientRepo.findActiveById(tenantId.getValue(), r.getClientId())
                .map(RecAgencyClient::getTradingName).orElse("Unknown");
        log.info("Requisition updated tenant={} requisition={}", tenantId.getValue(), r.getRequisitionNumber());
        return toRequisitionResponse(r, clientName);
    }

    @Transactional
    public RequisitionResponse reopenRequisition(TenantId tenantId, UUID id) {
        RecAgencyRequisition r = findRequisition(tenantId, id);
        r.reopen();
        requisitionRepo.save(r);
        String clientName = clientRepo.findActiveById(tenantId.getValue(), r.getClientId())
                .map(RecAgencyClient::getTradingName).orElse("Unknown");
        log.info("Requisition reopened tenant={} requisition={}", tenantId.getValue(), r.getRequisitionNumber());
        return toRequisitionResponse(r, clientName);
    }


    // ── Helpers ───────────────────────────────────────────────────────────────

    private RecAgencyClient findActiveClient(TenantId tenantId, UUID id) {
        return clientRepo.findActiveById(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("AgencyClient", id.toString()));
    }

    private RecAgencyRequisition findRequisition(TenantId tenantId, UUID id) {
        return requisitionRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Requisition", id.toString()));
    }

    private RecAgencyPlacement findPlacement(TenantId tenantId, UUID id) {
        return placementRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Placement", id.toString()));
    }

    /**
     * Falls back to the standard 15.00% default if no profile has been
     * saved yet — matches RecAgencyProfile's own field default, so a
     * client created before the agency ever visits Settings still gets
     * a sane effectivePlacementFeePct instead of null.
     */
    private BigDecimal defaultFeePct(TenantId tenantId) {
        return profileRepo.findByTenantId(tenantId.getValue())
                .map(RecAgencyProfile::getDefaultPlacementFeePct)
                .orElse(new BigDecimal("15.00"));
    }

    private AgencyProfileResponse toProfileResponse(RecAgencyProfile p) {
        return new AgencyProfileResponse(p.getId(), p.getAgencyName(), p.getRegistrationNumber(),
                p.getEmail(), p.getPhone(), p.getPhysicalAddress(), p.getLogoUrl(),
                p.getDefaultPlacementFeePct(), p.isRequireSubmissionConsent(), p.isRequireClientAgreement(), p.getPeaRegistrationNumber());
    }

    /** The quick create and edit calls carry no confirmation, so flagged wording is refused outright; the full role form has the way to confirm it. */
    private static void rejectUnlawfulWording(String title, String description) {
        RecAgencyAdvertRules.firstBlock(title, description).ifPresent(f -> {
            throw new HandyFlowException("This wording may be unlawful. " + f.text() + " Use the full role form to confirm wording you have checked.",
                    HttpStatus.UNPROCESSABLE_ENTITY, "ADVERT_WORDING");
        });
    }

    private AgencyClientResponse toClientResponse(RecAgencyClient c, BigDecimal agencyDefault) {
        BigDecimal effective = c.getPlacementFeePct() != null ? c.getPlacementFeePct() : agencyDefault;
        return new AgencyClientResponse(c.getId(), c.getTradingName(), c.getRegistrationNumber(),
                c.getIndustry(), c.getPlacementFeePct(), effective, c.getGuaranteePeriodDays(),
                c.getContactName(), c.getContactEmail(), c.getContactPhone(),
                c.getOnboardedAt(), c.getStatus(), c.getNotes(), c.getCreatedAt());
    }

    private RequisitionResponse toRequisitionResponse(RecAgencyRequisition r, String clientName) {
        int candidateCount = placementRepo.findByRequisition(r.getId()).size();
        return new RequisitionResponse(r.getId(), r.getClientId(), clientName, r.getRequisitionNumber(),
                r.getTitle(), r.getDescription(), r.getSalaryMin(), r.getSalaryMax(), r.getLocation(),
                r.getEmploymentType(), r.getStatus(), r.getTargetStartDate(), r.getNotes(),
                candidateCount, r.getCreatedAt());
    }

    private CandidateResponse toCandidateResponse(RecAgencyCandidate c) {
        return new CandidateResponse(c.getId(), c.getFullName(), c.getEmail(), c.getPhone(),
                c.getCurrentTitle(), c.getCurrentEmployer(), c.getSkills(), c.getSource(),
                c.getCvFileName(), c.getCvStorageKey() != null || c.getCvEvidenceId() != null,
                c.getNotes(), c.getStatus(), c.getCreatedAt(),
                c.getCity(), c.getProvince(), c.getNoticePeriod(), c.getExpectedSalary(),
                c.getWorkAuthorisation(), c.getYearsExperience(), c.getHighestQualification());
    }

    private PlacementResponse toPlacementResponse(RecAgencyPlacement p, String requisitionTitle, String candidateName) {
        return new PlacementResponse(p.getId(), p.getRequisitionId(), requisitionTitle,
                p.getCandidateId(), candidateName, p.getClientId(), p.getStage(),
                p.getOfferedSalary(), p.getPlacementFeeAmount(), p.getPlacedAt(),
                p.getGuaranteeEndsAt(), p.getNotes(), p.getCreatedAt(),
                p.getSubmissionConsentId() != null, p.getSubmissionAgreementId() != null,
                p.getPlacementFeePct(), p.getFeeSource());
    }

    private AgencyInvoiceResponse toInvoiceResponse(RecAgencyInvoice inv) {
        return new AgencyInvoiceResponse(inv.getId(), inv.getInvoiceNumber(), inv.getDescription(),
                inv.getInvoiceDate(), inv.getDueDate(), inv.getSubtotal(), inv.getVatAmount(),
                inv.getTotal(), inv.getAmountPaid(), inv.balance(), inv.getStatus(),
                inv.getSentAt(), inv.getPaidAt(), inv.getPlacementId(),
                inv.getCreditedAmount(), inv.refundDue(), inv.isCreditNoteRequired(), inv.getCreditNoteReason());
    }

    private PortalAccessGrantResponse toGrantResponse(RecPortalAccessGrant g) {
        return new PortalAccessGrantResponse(g.getId(), g.getInviteEmail(), g.getStatus(),
                g.getInvitedAt(), g.getAcceptedAt(), g.getRevokedAt());
    }

    private void postInvoiceRevenueJournal(TenantId tenantId, RecAgencyInvoice invoice,
                                           BigDecimal subtotal, BigDecimal vatAmount) {
        if (seams != null && seams.skip(tenantId, "accounting", "recruitmentagency:invoice")) return;
        try {
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            UUID revenueAccountId = findAccountByCode(tenantId, REVENUE_ACCOUNT_CODE);
            if (arAccountId == null || revenueAccountId == null) {
                queueUnposted(tenantId, PostingKeys.of("recruitmentagency", "invoice-issued", invoice.getId()),
                        "Recruitment agency invoice " + invoice.getInvoiceNumber(),
                        "The chart of accounts has no account " + AR_ACCOUNT_CODE + " (receivables) or " + REVENUE_ACCOUNT_CODE + " (revenue)");
                return;
            }
            boolean hasVat = vatAmount != null && vatAmount.compareTo(BigDecimal.ZERO) > 0;
            UUID vatAccountId = null;
            if (hasVat) {
                vatAccountId = findAccountByCode(tenantId, VAT_ACCOUNT_CODE);
                if (vatAccountId == null) {
                    queueUnposted(tenantId, PostingKeys.of("recruitmentagency", "invoice-issued", invoice.getId()),
                            "Recruitment agency invoice " + invoice.getInvoiceNumber(),
                            "The chart of accounts has no VAT output account " + VAT_ACCOUNT_CODE);
                    return;
                }
            }

            List<CreateJournalEntryRequest.JournalLineRequest> lines = new ArrayList<>();
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    arAccountId, (invoice.isTemp() ? "Temp staffing — " : "Recruitment fee — ") + invoice.getInvoiceNumber(), invoice.getTotal(), null));
            lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                    revenueAccountId, (invoice.isTemp() ? "Temp staffing revenue — " : "Placement fee revenue — ") + invoice.getInvoiceNumber(), null, subtotal));
            if (hasVat) {
                lines.add(new CreateJournalEntryRequest.JournalLineRequest(
                        vatAccountId, "VAT output — " + invoice.getInvoiceNumber(), null, vatAmount));
            }

            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    LocalDate.now(), "Recruitment agency invoice: " + invoice.getInvoiceNumber(),
                    invoice.getInvoiceNumber(), "MANUAL", lines);

            // Finance patch F3/F4: posted once per business event, in its own transaction; a failure is queued in Accounting.
            JournalEntryResponse created = accountingFacade.postOnceOrRecord(tenantId, PostingKeys.of("recruitmentagency", "invoice-issued", invoice.getId()), req);
            log.info("Posted revenue journal for recruitment agency invoice={} tenant={}",
                    invoice.getInvoiceNumber(), tenantId);
        } catch (Exception e) {
            log.error("Failed to post revenue journal for invoice={} tenant={}: {}",
                    invoice.getId(), tenantId, e.getMessage(), e);
        }
    }

    private void postPaymentJournal(TenantId tenantId, RecAgencyInvoice invoice, UUID paymentId,
                                    BigDecimal amount, UUID bankAccountId) {
        if (seams != null && seams.skip(tenantId, "accounting", "recruitmentagency:payment")) return;
        try {
            if (bankAccountId == null) {
                queueUnposted(tenantId, PostingKeys.of("recruitmentagency", "payment-received", paymentId),
                        "Payment on recruitment agency invoice " + invoice.getInvoiceNumber(),
                        "No bank account was chosen, so the ledger does not know where the money was received");
                return;
            }
            Optional<UUID> bankGl = accountingFacade.resolveBankAccountGL(tenantId, bankAccountId);
            if (bankGl.isEmpty()) {
                queueUnposted(tenantId, PostingKeys.of("recruitmentagency", "payment-received", paymentId),
                        "Payment on recruitment agency invoice " + invoice.getInvoiceNumber(),
                        "The chosen bank account is not linked to a ledger account");
                return;
            }
            UUID arAccountId = findAccountByCode(tenantId, AR_ACCOUNT_CODE);
            if (arAccountId == null) {
                queueUnposted(tenantId, PostingKeys.of("recruitmentagency", "payment-received", paymentId),
                        "Payment on recruitment agency invoice " + invoice.getInvoiceNumber(),
                        "The chart of accounts has no receivables account " + AR_ACCOUNT_CODE);
                return;
            }

            List<CreateJournalEntryRequest.JournalLineRequest> lines = List.of(
                    new CreateJournalEntryRequest.JournalLineRequest(
                            bankGl.get(), "Payment received — " + invoice.getInvoiceNumber(), amount, null),
                    new CreateJournalEntryRequest.JournalLineRequest(
                            arAccountId, "Payment received — " + invoice.getInvoiceNumber(), null, amount));

            CreateJournalEntryRequest req = new CreateJournalEntryRequest(
                    LocalDate.now(), "Payment received: " + invoice.getInvoiceNumber(),
                    invoice.getInvoiceNumber(), "PAYMENT", lines);

            // Finance patch F4: own transaction, failures queued in Accounting. Keyed on the payment's own id (hardening patch), so a
            // retry from the queue posts once, and a repeated click is stopped earlier by the idempotency key.
            JournalEntryResponse created = accountingFacade.postOnceOrRecord(tenantId,
                    PostingKeys.of("recruitmentagency", "payment-received", paymentId), req);
            log.info("Posted payment journal for invoice={} tenant={}", invoice.getInvoiceNumber(), tenantId);
        } catch (Exception e) {
            log.error("Failed to post payment journal for invoice={} tenant={}: {}",
                    invoice.getId(), tenantId, e.getMessage(), e);
        }
    }

    /** A posting that could not be built is put in Accounting's posting-problems queue, where it is seen and can be retried, as well as logged. */
    private void queueUnposted(TenantId tenantId, String sourceKey, String summary, String reason) {
        log.warn("{} not posted for tenant={}: {}", summary, tenantId, reason);
        accountingFacade.recordPostingFailure(tenantId, sourceKey, summary, reason);
    }

    private UUID findAccountByCode(TenantId tenantId, String code) {
        return accountingFacade.getAccounts(tenantId).stream()
                .filter(a -> code.equals(a.accountCode()))
                .map(a -> a.id())
                .findFirst()
                .orElse(null);
    }

}