package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.*;
import za.co.handyflow.platform.payrollbureau.domain.rules.CorrectionRules;
import za.co.handyflow.platform.payrollbureau.dto.PayComponentDtos.RunItemResponse;
import za.co.handyflow.platform.payrollbureau.dto.PayComponentDtos.SetRunItemRequest;
import za.co.handyflow.platform.payrollbureau.dto.PayCorrectionDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.*;

/** Arrears and overpayment recoveries, approved by the client's reviewer and applied as pay items on draft runs. */
@Service("payBureauCorrectionService")
@RequiredArgsConstructor
public class PayCorrectionService {

    private final PayCorrectionRepository correctionRepo;
    private final PayCorrectionInstalmentRepository instalmentRepo;
    private final PayClientRepository clientRepo;
    private final PayEmployeeRepository employeeRepo;
    private final PayRunRepository runRepo;
    private final PayComponentRepository componentRepo;
    private final PayComponentService componentService;
    private final PayStaffDirectory staffDirectory;

    @Transactional(readOnly = true)
    public List<Correction> list(TenantId tenantId) {
        UUID tid = tenantId.getValue();
        List<PayCorrection> all = correctionRepo.findAllByTenant(tid);
        if (all.isEmpty()) return List.of();
        Map<UUID, List<PayCorrectionInstalment>> byCorrection = new HashMap<>();
        instalmentRepo.findByCorrections(tid, all.stream().map(PayCorrection::getId).toList())
                .forEach(i -> byCorrection.computeIfAbsent(i.getCorrectionId(), k -> new ArrayList<>()).add(i));
        Map<UUID, String> staff = staffNames(tid);
        Map<UUID, PayRun> runs = new HashMap<>();
        Map<UUID, PayClient> clients = new HashMap<>();
        Map<UUID, PayEmployee> employees = new HashMap<>();
        List<Correction> out = new ArrayList<>();
        for (PayCorrection c : all) {
            out.add(toDto(c, byCorrection.getOrDefault(c.getId(), List.of()), staff, runs, clients, employees));
        }
        return out;
    }

    @Transactional
    public Correction raise(TenantId tenantId, UUID clientId, UUID userId, RaiseRequest req) {
        UUID tid = tenantId.getValue();
        clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        String kind = req.kind() == null ? null : req.kind().trim().toUpperCase();
        String problem = CorrectionRules.raiseProblem(kind, req.amount(), req.instalments(), req.reason());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_CORRECTION");
        PayEmployee emp = employeeRepo.findActiveById(tid, req.employeeId())
                .orElseThrow(() -> new ResourceNotFoundException("PayEmployee", req.employeeId().toString()));
        if (!emp.getPayClientId().equals(clientId)) {
            throw new HandyFlowException("That employee does not belong to this client.", HttpStatus.BAD_REQUEST, "EMPLOYEE_NOT_IN_CLIENT");
        }
        correctionRepo.holdNumbers("pay-correction:" + tid);   // corrections are never deleted, so the count cannot go back
        String number = String.format("COR-%04d", correctionRepo.countByTenant(tid) + 1);
        PayCorrection c = correctionRepo.save(PayCorrection.raise(tid, clientId, emp.getId(), emp.getFullName(), number, kind,
                req.amount(), req.instalments(), req.reason(), req.agreementOnFile(), userId));
        List<BigDecimal> plan = CorrectionRules.plan(req.amount(), req.instalments());
        for (int i = 0; i < plan.size(); i++) instalmentRepo.save(PayCorrectionInstalment.planned(tid, c.getId(), i + 1, plan.get(i)));
        return one(tenantId, c.getId());
    }

    @Transactional
    public Correction approve(TenantId tenantId, UUID id, UUID userId, boolean admin, String note) {
        PayCorrection c = load(tenantId, id);
        String problem = CorrectionRules.decideProblem(c.getStatus(), c.getRaisedBy(), userId, reviewerOf(tenantId, c), admin);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.FORBIDDEN, "CANNOT_DECIDE");
        c.approve(userId, note);
        correctionRepo.save(c);
        return one(tenantId, id);
    }

    @Transactional
    public Correction reject(TenantId tenantId, UUID id, UUID userId, boolean admin, String note) {
        PayCorrection c = load(tenantId, id);
        String problem = CorrectionRules.decideProblem(c.getStatus(), c.getRaisedBy(), userId, reviewerOf(tenantId, c), admin);
        if (problem == null) problem = CorrectionRules.rejectProblem(note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_DECIDE");
        c.reject(userId, note);
        correctionRepo.save(c);
        return one(tenantId, id);
    }

    /** Stops a correction. Instalments already on runs stay where they are; take them off the draft runs first if they should go. */
    @Transactional
    public Correction cancel(TenantId tenantId, UUID id, UUID userId, String note) {
        PayCorrection c = load(tenantId, id);
        String problem = CorrectionRules.cancelProblem(c.getStatus(), note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_CANCEL");
        c.cancel(userId, note);
        correctionRepo.save(c);
        return one(tenantId, id);
    }

    /** Draft runs of the client this correction could go on. */
    @Transactional(readOnly = true)
    public List<CandidateRun> candidateRuns(TenantId tenantId, UUID id) {
        PayCorrection c = load(tenantId, id);
        PayEmployee emp = employeeRepo.findActiveById(tenantId.getValue(), c.getPayEmployeeId()).orElse(null);
        List<CandidateRun> out = new ArrayList<>();
        for (PayRun r : runRepo.findOpen(tenantId.getValue())) {
            if (!"DRAFT".equals(r.getStatus()) || !r.getPayClientId().equals(c.getPayClientId())) continue;
            if (emp != null && !Objects.equals(r.getPayGroupId(), emp.getPayGroupId())) continue;
            out.add(new CandidateRun(r.getId(), r.getPayRunNumber(), r.getPeriodStart(), r.getPeriodEnd(), r.getPayDate()));
        }
        return out;
    }

    @Transactional
    public Correction apply(TenantId tenantId, UUID instalmentId, UUID userId, UUID runId) {
        UUID tid = tenantId.getValue();
        PayCorrectionInstalment inst = instalmentRepo.findByTenantAndId(tid, instalmentId)
                .orElseThrow(() -> new ResourceNotFoundException("PayCorrectionInstalment", instalmentId.toString()));
        PayCorrection c = load(tenantId, inst.getCorrectionId());
        PayRun run = runRepo.findByTenantAndId(tid, runId).orElseThrow(() -> new ResourceNotFoundException("PayRun", runId.toString()));
        List<PayCorrectionInstalment> all = instalmentRepo.findByCorrection(tid, c.getId());
        boolean earlierPlanned = all.stream().anyMatch(i -> i.getSequence() < inst.getSequence() && CorrectionRules.PLANNED.equals(i.getStatus()));
        boolean runUsed = all.stream().anyMatch(i -> runId.equals(i.getPayRunId()));
        PayComponent component = component(tenantId, CorrectionRules.componentCode(c.getKind()));
        boolean itemThere = componentService.itemsOfRun(tenantId, runId).stream()
                .anyMatch(i -> c.getPayEmployeeId().equals(i.payEmployeeId()) && component.getId().equals(i.componentId()));
        String problem = CorrectionRules.applyProblem(c.getStatus(), inst.getStatus(), earlierPlanned, run.getStatus(),
                run.getPayClientId().equals(c.getPayClientId()), itemThere, runUsed);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_APPLY");
        String note = (c.getCorrectionNumber() + " " + (CorrectionRules.ARREARS.equals(c.getKind()) ? "arrears" : "recovery")
                + " " + inst.getSequence() + "/" + c.getInstalments() + ": " + c.getReason());
        if (note.length() > 200) note = note.substring(0, 200);
        componentService.setItem(tenantId, runId, new SetRunItemRequest(c.getPayEmployeeId(), component.getId(), inst.getAmount(), note));
        inst.apply(runId, userId);
        instalmentRepo.save(inst);
        if (instalmentRepo.findByCorrection(tid, c.getId()).stream().allMatch(i -> CorrectionRules.APPLIED.equals(i.getStatus()))) {
            c.complete();
            correctionRepo.save(c);
        }
        return one(tenantId, c.getId());
    }

    @Transactional
    public Correction unapply(TenantId tenantId, UUID instalmentId) {
        UUID tid = tenantId.getValue();
        PayCorrectionInstalment inst = instalmentRepo.findByTenantAndId(tid, instalmentId)
                .orElseThrow(() -> new ResourceNotFoundException("PayCorrectionInstalment", instalmentId.toString()));
        PayCorrection c = load(tenantId, inst.getCorrectionId());
        PayRun run = inst.getPayRunId() == null ? null : runRepo.findByTenantAndId(tid, inst.getPayRunId()).orElse(null);
        String problem = CorrectionRules.unapplyProblem(inst.getStatus(), run == null ? null : run.getStatus());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_TAKE_OFF");
        if (run != null && "DRAFT".equals(run.getStatus())) {
            // Remove the pay item only if it is still the one this instalment made; someone may have changed it by hand.
            PayComponent component = component(tenantId, CorrectionRules.componentCode(c.getKind()));
            for (RunItemResponse item : componentService.itemsOfRun(tenantId, run.getId())) {
                if (c.getPayEmployeeId().equals(item.payEmployeeId()) && component.getId().equals(item.componentId())) {
                    if (item.amount() != null && item.amount().compareTo(inst.getAmount()) != 0) {
                        throw new HandyFlowException("The pay item on the run was changed by hand. Remove it on the run, then take this off.",
                                HttpStatus.CONFLICT, "ITEM_CHANGED");
                    }
                    componentService.removeItem(tenantId, run.getId(), item.id());
                }
            }
        }
        inst.release();
        instalmentRepo.save(inst);
        if (CorrectionRules.COMPLETED.equals(c.getStatus())) { c.reopenApproved(); correctionRepo.save(c); }
        return one(tenantId, c.getId());
    }

    // ── internals ─────────────────────────────────────────────────────────────

    private PayCorrection load(TenantId tenantId, UUID id) {
        return correctionRepo.findByTenantAndId(tenantId.getValue(), id).orElseThrow(() -> new ResourceNotFoundException("PayCorrection", id.toString()));
    }

    private UUID reviewerOf(TenantId tenantId, PayCorrection c) {
        return clientRepo.findActiveById(tenantId.getValue(), c.getPayClientId()).map(PayClient::getReviewerUserId).orElse(null);
    }

    /** The standard component for this kind of correction; the catalogue is made first if it does not exist yet. */
    private PayComponent component(TenantId tenantId, String code) {
        componentService.list(tenantId);
        PayComponent c = componentRepo.findByCode(tenantId.getValue(), code)
                .orElseThrow(() -> new HandyFlowException("The pay item " + code + " does not exist. Make it under Pay Items first.", HttpStatus.CONFLICT, "NO_COMPONENT"));
        if (!c.isActive()) throw new HandyFlowException("The pay item " + c.getName() + " is archived. Restore it, or make another with code " + code + ".", HttpStatus.CONFLICT, "COMPONENT_ARCHIVED");
        return c;
    }

    private Correction one(TenantId tenantId, UUID id) {
        PayCorrection c = load(tenantId, id);
        return toDto(c, instalmentRepo.findByCorrection(tenantId.getValue(), id), staffNames(tenantId.getValue()),
                new HashMap<>(), new HashMap<>(), new HashMap<>());
    }

    private Map<UUID, String> staffNames(UUID tenantId) {
        Map<UUID, String> m = new HashMap<>();
        staffDirectory.activeStaff(tenantId).forEach(s -> m.put(s.userId(), s.name()));
        return m;
    }

    private Correction toDto(PayCorrection c, List<PayCorrectionInstalment> instalments, Map<UUID, String> staff,
                             Map<UUID, PayRun> runs, Map<UUID, PayClient> clients, Map<UUID, PayEmployee> employees) {
        UUID tid = c.getTenantId();
        PayClient client = clients.computeIfAbsent(c.getPayClientId(), id -> clientRepo.findActiveById(tid, id).orElse(null));
        PayEmployee emp = employees.computeIfAbsent(c.getPayEmployeeId(), id -> employeeRepo.findById(id).orElse(null));
        List<Instalment> items = new ArrayList<>();
        BigDecimal largest = BigDecimal.ZERO;
        for (PayCorrectionInstalment i : instalments) {
            PayRun run = i.getPayRunId() == null ? null : runs.computeIfAbsent(i.getPayRunId(), id -> runRepo.findById(id).orElse(null));
            items.add(new Instalment(i.getId(), i.getSequence(), i.getAmount(), i.getStatus(), i.getPayRunId(),
                    run == null ? null : run.getPayRunNumber(), run == null ? null : run.getStatus(), i.getAppliedAt()));
            if (i.getAmount().compareTo(largest) > 0) largest = i.getAmount();
        }
        // Only a correction still to be decided or applied needs its warnings; once done they are history.
        boolean live = CorrectionRules.RAISED.equals(c.getStatus()) || CorrectionRules.APPROVED.equals(c.getStatus());
        List<String> warnings = live ? CorrectionRules.warnings(c.getKind(), largest, emp == null ? null : emp.getGrossSalary(), c.isAgreementOnFile()) : List.of();
        return new Correction(c.getId(), c.getCorrectionNumber(), c.getPayClientId(), client == null ? null : client.getTradingName(),
                c.getPayEmployeeId(), c.getEmployeeName(), c.getKind(), c.getTotalAmount(), c.getInstalments(), c.getReason(),
                c.isAgreementOnFile(), c.getStatus(), c.getRaisedAt(), staff.get(c.getRaisedBy()), staff.get(c.getDecidedBy()),
                c.getDecidedAt(), c.getDecisionNote(), warnings, items);
    }
}
