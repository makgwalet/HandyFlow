package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClient;
import za.co.handyflow.platform.payrollbureau.domain.model.PayRun;
import za.co.handyflow.platform.payrollbureau.domain.model.PayRunException;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayClientRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayRunExceptionRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayRunRepository;
import za.co.handyflow.platform.payrollbureau.domain.rules.ExceptionRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.RunReviewRules;
import za.co.handyflow.platform.payrollbureau.dto.PayExceptionDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/** Run-review findings of every open run, kept so they can be explained and followed up. */
@Service
@RequiredArgsConstructor
public class PayExceptionService {

    private final PayRunRepository runRepo;
    private final PayClientRepository clientRepo;
    private final PayRunExceptionRepository exceptionRepo;
    private final PayrollBureauService bureauService;
    private final PayStaffDirectory staffDirectory;

    /** Every open run's exceptions, refreshed from the run checks first. Fixed ones are left out. */
    @Transactional
    public Workspace workspace(TenantId tenantId) {
        List<PayRun> runs = runRepo.findOpen(tenantId.getValue());
        for (PayRun r : runs) sync(tenantId, r);
        if (runs.isEmpty()) return new Workspace(0, 0, 0, List.of());
        Map<UUID, PayRun> runById = new HashMap<>();
        runs.forEach(r -> runById.put(r.getId(), r));
        List<PayRunException> live = exceptionRepo.findLiveByRuns(tenantId.getValue(), new ArrayList<>(runById.keySet()));
        Map<UUID, PayClient> clients = new HashMap<>();
        for (PayRun r : runs) clients.computeIfAbsent(r.getPayClientId(), id -> clientRepo.findActiveById(tenantId.getValue(), id).orElse(null));
        List<Item> items = new ArrayList<>();
        for (PayRunException e : live) {
            items.add(toItem(e, runById.get(e.getPayRunId()), clients.get(e.getPayClientId())));
        }
        items.sort((a, b) -> ExceptionRules.compare(a.severity(), a.status(), a.payDate(), b.severity(), b.status(), b.payDate()));
        int blocking = (int) items.stream().filter(i -> RunReviewRules.BLOCK.equals(i.severity())).count();
        int open = (int) items.stream().filter(i -> ExceptionRules.OPEN.equals(i.status()) && !RunReviewRules.BLOCK.equals(i.severity())).count();
        int explained = (int) items.stream().filter(i -> ExceptionRules.EXPLAINED.equals(i.status())).count();
        return new Workspace(blocking, open, explained, items);
    }

    /** One run's exceptions, refreshed first, including explained ones, for the reviewer. */
    @Transactional
    public List<Item> forRun(TenantId tenantId, UUID runId) {
        PayRun run = runRepo.findByTenantAndId(tenantId.getValue(), runId)
                .orElseThrow(() -> new ResourceNotFoundException("PayRun", runId.toString()));
        if (isOpen(run)) sync(tenantId, run);
        PayClient client = clientRepo.findActiveById(tenantId.getValue(), run.getPayClientId()).orElse(null);
        List<Item> items = new ArrayList<>();
        for (PayRunException e : exceptionRepo.findByRun(tenantId.getValue(), runId)) {
            if (!ExceptionRules.CLEARED.equals(e.getStatus())) items.add(toItem(e, run, client));
        }
        items.sort((a, b) -> ExceptionRules.compare(a.severity(), a.status(), a.payDate(), b.severity(), b.status(), b.payDate()));
        return items;
    }

    @Transactional
    public Item explain(TenantId tenantId, UUID exceptionId, UUID userId, String note) {
        PayRunException e = load(tenantId, exceptionId);
        String problem = ExceptionRules.explainProblem(e.getSeverity(), e.getStatus(), note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_EXPLAIN");
        String who = userId == null ? null : staffDirectory.find(tenantId.getValue(), userId).map(s -> s.name()).orElse(null);
        e.explain(note, userId, who);
        exceptionRepo.save(e);
        return toItem(e);
    }

    @Transactional
    public Item withdraw(TenantId tenantId, UUID exceptionId) {
        PayRunException e = load(tenantId, exceptionId);
        String problem = ExceptionRules.reopenProblem(e.getStatus());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_REOPEN");
        e.withdraw();
        exceptionRepo.save(e);
        return toItem(e);
    }

    // ── internals ─────────────────────────────────────────────────────────────

    private boolean isOpen(PayRun run) {
        return List.of("DRAFT", "CALCULATED", "APPROVED", "AWAITING_CLIENT", "CLIENT_APPROVED").contains(run.getStatus());
    }

    private PayRunException load(TenantId tenantId, UUID id) {
        return exceptionRepo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("PayRunException", id.toString()));
    }

    /** Bring the stored exceptions for the run's current stage in line with what the run checks report now. */
    private void sync(TenantId tenantId, PayRun run) {
        String stage = ExceptionRules.currentStage(run.getStatus());
        List<RunReviewRules.Finding> current = bureauService.reviewPayRun(tenantId, run.getId()).findings().stream()
                .map(i -> new RunReviewRules.Finding(i.severity(), i.code(), i.employeeId(), i.employeeName(), i.message())).toList();
        Map<String, PayRunException> stored = new HashMap<>();
        Map<String, String> statuses = new HashMap<>();
        for (PayRunException e : exceptionRepo.findByRun(tenantId.getValue(), run.getId())) {
            if (!stage.equals(e.getStage())) {
                // A finding of the other stage no longer applies; an explanation stays on record for the reviewer.
                if (ExceptionRules.OPEN.equals(e.getStatus())) { e.clear(); exceptionRepo.save(e); }
                continue;
            }
            String k = ExceptionRules.key(e.getCode(), e.getEmployeeId());
            stored.put(k, e);
            statuses.put(k, e.getStatus());
        }
        ExceptionRules.Plan plan = ExceptionRules.plan(statuses, current);
        for (RunReviewRules.Finding f : plan.insert()) {
            exceptionRepo.save(PayRunException.seen(tenantId.getValue(), run.getId(), run.getPayClientId(), stage,
                    f.severity(), f.code(), f.employeeId(), f.employeeName(), f.message()));
        }
        for (RunReviewRules.Finding f : plan.refresh()) {
            PayRunException e = stored.get(ExceptionRules.key(f.code(), f.employeeId()));
            e.refresh(f.severity(), f.employeeName(), f.message());
            exceptionRepo.save(e);
        }
        for (String k : plan.reopen()) { PayRunException e = stored.get(k); e.reopenAfterClear(); exceptionRepo.save(e); }
        for (String k : plan.clear()) {
            PayRunException e = stored.get(k);
            // An explained warning that no longer shows has simply been fixed; the reason stays on record.
            e.clear();
            exceptionRepo.save(e);
        }
    }

    private Item toItem(PayRunException e) {
        PayRun run = runRepo.findByTenantAndId(e.getTenantId(), e.getPayRunId()).orElse(null);
        PayClient client = clientRepo.findActiveById(e.getTenantId(), e.getPayClientId()).orElse(null);
        return toItem(e, run, client);
    }

    private Item toItem(PayRunException e, PayRun run, PayClient client) {
        return new Item(e.getId(), e.getPayRunId(), run == null ? null : run.getPayRunNumber(), run == null ? null : run.getStatus(),
                run == null ? null : run.getPayDate(), e.getPayClientId(), client == null ? null : client.getTradingName(),
                client == null ? null : client.getConsultantUserId(), client == null ? null : client.getConsultantName(),
                e.getSeverity(), e.getCode(), e.getEmployeeId(), e.getEmployeeName(), e.getMessage(), e.getStatus(), e.getNote(),
                e.getExplainedByName(), e.getExplainedAt(), e.getFirstSeenAt());
    }
}
