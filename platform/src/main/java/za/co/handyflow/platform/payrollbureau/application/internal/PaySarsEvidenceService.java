package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.*;
import za.co.handyflow.platform.payrollbureau.domain.rules.SarsEvidenceRules;
import za.co.handyflow.platform.payrollbureau.dto.PaySarsEvidenceDtos.*;
import za.co.handyflow.platform.shared.FileStorageService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.*;

/** Proof of each SARS filing: reference, acknowledgement, payment and outcome, kept against the filing deadline. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaySarsEvidenceService {

    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    private static final int PAST_DAYS = 120;
    private static final int AHEAD_DAYS = 45;

    private final PayDeadlineRepository deadlineRepo;
    private final PayClientRepository clientRepo;
    private final PayEmp201ReturnRepository returnRepo;
    private final PaySarsEvidenceRepository evidenceRepo;
    private final PaySarsEvidenceFileRepository fileRepo;
    private final PayrollBureauService bureauService;
    private final FileStorageService fileStorage;

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenantId, LocalDate today) {
        UUID tid = tenantId.getValue();
        List<PayDeadline> deadlines = deadlineRepo.findDueBetween(tid, today.minusDays(400), today.plusDays(AHEAD_DAYS));
        List<UUID> ids = deadlines.stream().map(PayDeadline::getId).toList();
        Map<UUID, PaySarsEvidence> evidence = new HashMap<>();
        Map<UUID, List<PaySarsEvidenceFile>> files = new HashMap<>();
        if (!ids.isEmpty()) {
            evidenceRepo.findByDeadlines(tid, ids).forEach(e -> evidence.put(e.getDeadlineId(), e));
            fileRepo.findByDeadlines(tid, ids).forEach(f -> files.computeIfAbsent(f.getDeadlineId(), k -> new ArrayList<>()).add(f));
        }
        Map<UUID, PayClient> clients = new HashMap<>();
        List<Row> rows = new ArrayList<>();
        for (PayDeadline d : deadlines) {
            PayClient client = clients.computeIfAbsent(d.getPayClientId(), id -> clientRepo.findActiveById(tid, id).orElse(null));
            if (client == null) continue; // offboarded
            PayEmp201Return ret = "EMP201".equals(d.getDeadlineType()) && d.getPeriodMonth() != null
                    ? returnRepo.findByMonth(tid, d.getPayClientId(), taxMonth(d)).orElse(null) : null;
            boolean returnFiled = ret != null && ret.isFiled();
            boolean filed = "FILED".equals(d.getStatus()) || returnFiled;
            String state = SarsEvidenceRules.state(filed, d.getAdjustedDueDate(), today);
            if (!SarsEvidenceRules.listed(d.getAdjustedDueDate(), state, today, PAST_DAYS, AHEAD_DAYS)) continue;
            PaySarsEvidence e = evidence.get(d.getId());
            List<PaySarsEvidenceFile> fs = files.getOrDefault(d.getId(), List.of());
            boolean hasAck = fs.stream().anyMatch(f -> SarsEvidenceRules.ACKNOWLEDGEMENT.equals(f.getKind()));
            LocalDate filedOn = d.getFiledDate() != null ? d.getFiledDate()
                    : returnFiled && ret.getFiledAt() != null ? ret.getFiledAt().atZone(ZONE).toLocalDate() : null;
            String reference = e != null && e.getFilingReference() != null ? e.getFilingReference() : returnFiled ? ret.getFilingReference() : null;
            rows.add(new Row(d.getId(), d.getPayClientId(), client.getTradingName(), client.getConsultantName(), d.getDeadlineType(), label(d),
                    d.getAdjustedDueDate(), state, filedOn, reference, SarsEvidenceRules.late(filed, filedOn, d.getAdjustedDueDate()),
                    ret == null ? null : ret.getTotalPayable(),
                    e == null ? null : e.getPaymentAmount(), e == null ? null : e.getPaidOn(), e == null ? null : e.getPaymentReference(),
                    e == null ? "NONE" : e.getOutcome(), e == null ? null : e.getOutcomeNote(),
                    SarsEvidenceRules.missingAcknowledgement(filed, hasAck),
                    fs.stream().map(f -> new FileInfo(f.getId(), f.getKind(), f.getFileName(), f.getSizeBytes(), f.getUploadedAt())).toList()));
        }
        rows.sort(Comparator.comparing((Row r) -> !SarsEvidenceRules.OVERDUE.equals(r.state()))
                .thenComparing(r -> !r.missingAcknowledgement()).thenComparing(Row::dueDate));
        return new Overview(today,
                (int) rows.stream().filter(r -> SarsEvidenceRules.OVERDUE.equals(r.state())).count(),
                (int) rows.stream().filter(Row::missingAcknowledgement).count(),
                (int) rows.stream().filter(r -> "QUERIED".equals(r.outcome()) || "PENALTY".equals(r.outcome())).count(), rows);
    }

    /** Makes the year's deadlines for every client that does not have them yet. */
    @Transactional
    public int generate(TenantId tenantId, int year) {
        if (year < 2020 || year > 2100) throw new HandyFlowException("Choose a year between 2020 and 2100.", HttpStatus.BAD_REQUEST, "INVALID_YEAR");
        int clients = 0;
        for (PayClient c : clientRepo.findAllActive(tenantId.getValue(), Pageable.unpaged()).getContent()) {
            bureauService.generateDeadlines(tenantId, c.getId(), year);
            clients++;
        }
        return clients;
    }

    @Transactional
    public void recordFiling(TenantId tenantId, UUID deadlineId, UUID userId, String reference, LocalDate filedOn) {
        PayDeadline d = deadline(tenantId, deadlineId);
        String problem = SarsEvidenceRules.filingProblem(reference, filedOn, LocalDate.now(ZONE));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_FILING");
        d.markFiled(filedOn);
        deadlineRepo.save(d);
        PaySarsEvidence e = evidence(tenantId, d);
        e.setFiling(reference, userId);
        evidenceRepo.save(e);
    }

    @Transactional
    public void recordPayment(TenantId tenantId, UUID deadlineId, UUID userId, BigDecimal amount, LocalDate paidOn, String reference) {
        PayDeadline d = deadline(tenantId, deadlineId);
        String problem = SarsEvidenceRules.paymentProblem(amount, paidOn, reference, LocalDate.now(ZONE));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_PAYMENT");
        PaySarsEvidence e = evidence(tenantId, d);
        e.setPayment(amount, paidOn, reference, userId);
        evidenceRepo.save(e);
    }

    @Transactional
    public void recordOutcome(TenantId tenantId, UUID deadlineId, UUID userId, String outcome, String note) {
        PayDeadline d = deadline(tenantId, deadlineId);
        String o = outcome == null ? null : outcome.trim().toUpperCase();
        String problem = SarsEvidenceRules.outcomeProblem(o, note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_OUTCOME");
        PaySarsEvidence e = evidence(tenantId, d);
        e.setOutcome(o, note, userId);
        evidenceRepo.save(e);
    }

    @Transactional
    public FileInfo upload(TenantId tenantId, UUID deadlineId, UUID userId, String kind, MultipartFile file) {
        PayDeadline d = deadline(tenantId, deadlineId);
        if (file == null || file.isEmpty()) throw new HandyFlowException("Choose a file to upload.", HttpStatus.BAD_REQUEST, "INVALID_FILE");
        String k = kind == null ? null : kind.trim().toUpperCase();
        String name = file.getOriginalFilename() == null ? null : file.getOriginalFilename().replaceAll("[\\\\/\\r\\n\"]", "_");
        String problem = SarsEvidenceRules.fileProblem(k, name, file.getContentType(), file.getSize());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_FILE");
        String key;
        try {
            key = fileStorage.store("payrollbureau-sars-evidence/" + tenantId.getValue(), name, file.getContentType(), file.getBytes());
        } catch (IOException e) {
            log.error("Could not store SARS evidence for deadline {}: {}", deadlineId, e.getMessage(), e);
            throw new HandyFlowException("The file could not be saved. Try again.", HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILED");
        }
        PaySarsEvidenceFile f = fileRepo.save(PaySarsEvidenceFile.of(tenantId.getValue(), d.getId(), k, name, file.getContentType(), file.getSize(), key, userId));
        return new FileInfo(f.getId(), f.getKind(), f.getFileName(), f.getSizeBytes(), f.getUploadedAt());
    }

    @Transactional(readOnly = true)
    public Download download(TenantId tenantId, UUID fileId) {
        PaySarsEvidenceFile f = fileRepo.findByTenantAndId(tenantId.getValue(), fileId)
                .orElseThrow(() -> new ResourceNotFoundException("PaySarsEvidenceFile", fileId.toString()));
        try {
            return new Download(f.getFileName(), f.getContentType(), fileStorage.retrieve(f.getStorageKey()));
        } catch (IOException e) {
            throw new HandyFlowException("The file could not be read.", HttpStatus.INTERNAL_SERVER_ERROR, "STORAGE_FAILED");
        }
    }

    // ── internals ─────────────────────────────────────────────────────────────

    private PayDeadline deadline(TenantId tenantId, UUID id) {
        PayDeadline d = deadlineRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("PayDeadline", id.toString()));
        clientRepo.findActiveById(tenantId.getValue(), d.getPayClientId()).orElseThrow(() -> new ResourceNotFoundException("PayClient", d.getPayClientId().toString()));
        return d;
    }

    private PaySarsEvidence evidence(TenantId tenantId, PayDeadline d) {
        return evidenceRepo.findByDeadline(tenantId.getValue(), d.getId())
                .orElseGet(() -> PaySarsEvidence.forDeadline(tenantId.getValue(), d.getId(), d.getPayClientId()));
    }

    /** An EMP201 deadline falls in the month after the tax month it covers. */
    private static LocalDate taxMonth(PayDeadline d) { return LocalDate.of(d.getPeriodYear(), d.getPeriodMonth(), 1).minusMonths(1); }

    private static String label(PayDeadline d) {
        return switch (d.getDeadlineType()) {
            case "EMP201" -> {
                LocalDate m = taxMonth(d);
                yield "EMP201 · " + m.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + m.getYear();
            }
            case "EMP501_INTERIM" -> "EMP501 interim · March to August " + d.getPeriodYear();
            case "EMP501" -> "EMP501 annual · tax year ended February " + d.getPeriodYear();
            default -> d.getDeadlineType();
        };
    }
}
