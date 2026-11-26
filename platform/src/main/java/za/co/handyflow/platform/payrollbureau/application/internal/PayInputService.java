package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.*;
import za.co.handyflow.platform.payrollbureau.domain.rules.InputRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.SlaRules;
import za.co.handyflow.platform.payrollbureau.dto.CreatePayEmployeeRequest;
import za.co.handyflow.platform.payrollbureau.dto.PayComponentDtos.PayComponentResponse;
import za.co.handyflow.platform.payrollbureau.dto.PayComponentDtos.SetRunItemRequest;
import za.co.handyflow.platform.payrollbureau.dto.PayInputDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Client input collection. The client (through the portal) fills in one submission per pay period; the consultant
 * accepts or rejects each line, and accepting applies it: a pay item on the draft run, a new employee, a leaver, or a
 * salary or bank change held for approval like any other.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayInputService {

    private final PayInputPeriodRepository periodRepo;
    private final PayInputLineRepository lineRepo;
    private final PayClientRepository clientRepo;
    private final PayEmployeeRepository employeeRepo;
    private final PayRunRepository runRepo;
    private final PayPortalAccessGrantRepository grantRepo;
    private final PayComponentService componentService;
    private final PayrollBureauService bureauService;
    private final PayEmployeeChangeService changeService;

    // ── bureau side ──────────────────────────────────────────────────────────

    @Transactional
    public Period open(TenantId tenantId, UUID clientId, UUID userId, OpenPeriodRequest req) {
        PayClient c = client(tenantId.getValue(), clientId);
        if (req.periodStart() == null || req.periodEnd() == null || req.payDate() == null || req.periodEnd().isBefore(req.periodStart())) {
            throw bad("Enter the period start, period end and pay date.", "INVALID_PERIOD");
        }
        if (periodRepo.findByClientAndPeriod(clientId, req.periodStart(), req.periodEnd()).isPresent()) {
            throw new HandyFlowException("An input period for these dates already exists.", HttpStatus.CONFLICT, "PERIOD_EXISTS");
        }
        PayInputPeriod p = periodRepo.save(PayInputPeriod.open(tenantId.getValue(), clientId, req.periodStart(), req.periodEnd(),
                req.payDate(), SlaRules.cutoff(req.payDate(), c.getSlaInputsDays()), userId));
        return toPeriod(p, c.getTradingName(), List.of(), LocalDate.now());
    }

    @Transactional(readOnly = true)
    public List<Period> forClient(TenantId tenantId, UUID clientId, LocalDate today) {
        PayClient c = client(tenantId.getValue(), clientId);
        return periods(periodRepo.findByClient(clientId), c.getTradingName(), today);
    }

    @Transactional(readOnly = true)
    public PeriodDetail detail(TenantId tenantId, UUID periodId, LocalDate today) {
        PayInputPeriod p = period(tenantId.getValue(), periodId);
        return toDetail(p, client(tenantId.getValue(), p.getPayClientId()).getTradingName(), today);
    }

    @Transactional(readOnly = true)
    public List<QueueRow> queue(TenantId tenantId) {
        List<PayInputPeriod> submitted = periodRepo.findSubmitted(tenantId.getValue());
        if (submitted.isEmpty()) return List.of();
        Map<UUID, List<PayInputLine>> lines = lineRepo.findByPeriods(submitted.stream().map(PayInputPeriod::getId).toList())
                .stream().collect(Collectors.groupingBy(PayInputLine::getPeriodId));
        List<QueueRow> out = new ArrayList<>();
        for (PayInputPeriod p : submitted) {
            PayClient c = clientRepo.findActiveById(tenantId.getValue(), p.getPayClientId()).orElse(null);
            if (c == null) continue;
            int pending = (int) lines.getOrDefault(p.getId(), List.of()).stream().filter(l -> "PENDING".equals(l.getStatus())).count();
            out.add(new QueueRow(p.getId(), c.getId(), c.getTradingName(), c.getConsultantName(), p.getPeriodStart(), p.getPeriodEnd(),
                    p.getPayDate(), p.getCutoffDate(), p.getSubmittedAt(), pending));
        }
        return out;
    }

    @Transactional
    public PeriodDetail accept(TenantId tenantId, UUID lineId, UUID userId, LocalDate today) {
        PayInputLine l = line(tenantId.getValue(), lineId);
        PayInputPeriod p = period(tenantId.getValue(), l.getPeriodId());
        requirePending(l);
        String applied = apply(tenantId, p, l, userId);
        l.accept(userId, applied);
        lineRepo.save(l);
        return toDetail(p, client(tenantId.getValue(), p.getPayClientId()).getTradingName(), today);
    }

    @Transactional
    public PeriodDetail reject(TenantId tenantId, UUID lineId, UUID userId, String reason, LocalDate today) {
        PayInputLine l = line(tenantId.getValue(), lineId);
        PayInputPeriod p = period(tenantId.getValue(), l.getPeriodId());
        requirePending(l);
        if (reason == null || reason.isBlank()) throw bad("Say why the line is rejected so the client knows.", "REASON_REQUIRED");
        l.reject(userId, reason.trim().length() > 300 ? reason.trim().substring(0, 300) : reason.trim());
        lineRepo.save(l);
        return toDetail(p, client(tenantId.getValue(), p.getPayClientId()).getTradingName(), today);
    }

    @Transactional
    public PeriodDetail reopen(TenantId tenantId, UUID periodId, LocalDate today) {
        PayInputPeriod p = period(tenantId.getValue(), periodId);
        p.reopen();
        periodRepo.save(p);
        return toDetail(p, client(tenantId.getValue(), p.getPayClientId()).getTradingName(), today);
    }

    @Transactional
    public PeriodDetail close(TenantId tenantId, UUID periodId, LocalDate today) {
        PayInputPeriod p = period(tenantId.getValue(), periodId);
        p.close();
        periodRepo.save(p);
        return toDetail(p, client(tenantId.getValue(), p.getPayClientId()).getTradingName(), today);
    }

    @Transactional
    public PeriodDetail extend(TenantId tenantId, UUID periodId, LocalDate cutoff, LocalDate today) {
        PayInputPeriod p = period(tenantId.getValue(), periodId);
        if (cutoff == null) throw bad("Enter the new cut-off date.", "INVALID_CUTOFF");
        p.setCutoff(cutoff);
        periodRepo.save(p);
        return toDetail(p, client(tenantId.getValue(), p.getPayClientId()).getTradingName(), today);
    }

    // ── portal side ──────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Period> myPeriods(UUID portalUserId, UUID clientId, LocalDate today) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        PayClient c = client(g.getTenantId(), clientId);
        return periods(periodRepo.findByClient(clientId), c.getTradingName(), today);
    }

    @Transactional(readOnly = true)
    public PeriodDetail myPeriod(UUID portalUserId, UUID clientId, UUID periodId, LocalDate today) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        PayInputPeriod p = ownPeriod(g, clientId, periodId);
        return toDetail(p, client(g.getTenantId(), clientId).getTradingName(), today);
    }

    @Transactional
    public Options options(UUID portalUserId, UUID clientId) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        List<Option> employees = employeeRepo.findActiveByClient(clientId).stream()
                .map(e -> new Option(e.getId(), e.getFullName(), e.getEmployeeNumber())).toList();
        List<Option> components = componentService.list(TenantId.of(g.getTenantId())).stream()
                .filter(c -> "ACTIVE".equals(c.status()))
                .map(c -> new Option(c.id(), c.name(), c.code())).toList();
        return new Options(employees, components);
    }

    @Transactional
    public PeriodDetail addLine(UUID portalUserId, UUID clientId, UUID periodId, AddLineRequest req, LocalDate today) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        PayInputPeriod p = ownPeriod(g, clientId, periodId);
        requireEditable(p, today);
        String type = req.type() == null ? null : req.type().trim().toUpperCase();
        String problem = InputRules.lineProblem(new InputRules.Draft(type, req.employeeId(), req.componentId(), req.amount(), req.firstName(), req.lastName(),
                req.idNumber(), req.startDate(), req.endDate(), req.grossSalary(), req.bankName(), req.bankAccountNumber(), req.bankBranchCode()));
        if (problem != null) throw bad(problem, "INVALID_INPUT_LINE");
        if (req.employeeId() != null) {
            PayEmployee e = employeeRepo.findActiveById(g.getTenantId(), req.employeeId()).orElse(null);
            if (e == null || !e.getPayClientId().equals(clientId)) throw bad("That employee does not belong to this client.", "EMPLOYEE_NOT_IN_CLIENT");
        }
        if (req.componentId() != null) {
            boolean ok = componentService.list(TenantId.of(g.getTenantId())).stream().anyMatch(c -> c.id().equals(req.componentId()) && "ACTIVE".equals(c.status()));
            if (!ok) throw bad("That pay item is not available.", "INVALID_INPUT_LINE");
        }
        String note = trim(req.note(), 200);
        PayInputLine l = PayInputLine.create(g.getTenantId(), periodId, type).employee(req.employeeId()).pay(req.componentId(), req.amount())
                .person(trim(req.firstName(), 100), trim(req.lastName(), 100), trim(req.idNumber(), 20), trim(req.taxNumber(), 20))
                .dates(req.startDate(), req.endDate()).salary(req.grossSalary())
                .bank(trim(req.bankName(), 100), trim(req.bankAccountNumber(), 40), trim(req.bankBranchCode(), 20)).note(note);
        lineRepo.save(l);
        return toDetail(p, client(g.getTenantId(), clientId).getTradingName(), today);
    }

    @Transactional
    public PeriodDetail removeLine(UUID portalUserId, UUID clientId, UUID periodId, UUID lineId, LocalDate today) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        PayInputPeriod p = ownPeriod(g, clientId, periodId);
        requireEditable(p, today);
        PayInputLine l = line(g.getTenantId(), lineId);
        if (!l.getPeriodId().equals(periodId)) throw new ResourceNotFoundException("PayInputLine", lineId.toString());
        lineRepo.delete(l);
        return toDetail(p, client(g.getTenantId(), clientId).getTradingName(), today);
    }

    @Transactional
    public PeriodDetail setNotes(UUID portalUserId, UUID clientId, UUID periodId, String notes, LocalDate today) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        PayInputPeriod p = ownPeriod(g, clientId, periodId);
        requireEditable(p, today);
        p.setNotes(trim(notes, 1000));
        periodRepo.save(p);
        return toDetail(p, client(g.getTenantId(), clientId).getTradingName(), today);
    }

    @Transactional
    public PeriodDetail submit(UUID portalUserId, UUID clientId, UUID periodId, LocalDate today) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        PayInputPeriod p = ownPeriod(g, clientId, periodId);
        requireEditable(p, today);
        p.submit(portalUserId);
        periodRepo.save(p);
        log.info("Payroll bureau client inputs submitted period={} client={} by portalUser={}", periodId, clientId, portalUserId);
        return toDetail(p, client(g.getTenantId(), clientId).getTradingName(), today);
    }

    @Transactional
    public PeriodDetail myReopen(UUID portalUserId, UUID clientId, UUID periodId, LocalDate today) {
        PayPortalAccessGrant g = access(portalUserId, clientId);
        PayInputPeriod p = ownPeriod(g, clientId, periodId);
        boolean decided = lineRepo.findByPeriod(periodId).stream().anyMatch(l -> !"PENDING".equals(l.getStatus()));
        String problem = InputRules.reopenProblem(p.getStatus(), p.getCutoffDate(), today, decided);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "CANNOT_REOPEN");
        p.reopen();
        periodRepo.save(p);
        return toDetail(p, client(g.getTenantId(), clientId).getTradingName(), today);
    }

    // ── applying a line ──────────────────────────────────────────────────────

    private String apply(TenantId tenantId, PayInputPeriod p, PayInputLine l, UUID userId) {
        UUID tid = tenantId.getValue();
        switch (l.getLineType()) {
            case InputRules.VARIABLE_PAY -> {
                PayEmployee e = employee(tid, l.getEmployeeId(), p.getPayClientId());
                List<PayRun> drafts = runRepo.findDraftForPeriod(tid, p.getPayClientId(), p.getPeriodStart(), p.getPeriodEnd());
                PayRun run = drafts.stream().filter(r -> Objects.equals(r.getPayGroupId(), e.getPayGroupId())).findFirst()
                        .orElseThrow(() -> new HandyFlowException("There is no draft pay run for " + p.getPeriodStart() + " to " + p.getPeriodEnd()
                                + (drafts.isEmpty() ? "" : " for this employee's pay group") + ". Create it first, then accept the line.",
                                HttpStatus.CONFLICT, "NO_DRAFT_RUN"));
                componentService.setItem(tenantId, run.getId(), new SetRunItemRequest(e.getId(), l.getComponentId(), l.getAmount(), l.getNote()));
                return "Added to " + run.getPayRunNumber();
            }
            case InputRules.STARTER -> {
                var created = bureauService.createEmployee(tenantId, p.getPayClientId(), new CreatePayEmployeeRequest(
                        l.getFirstName(), l.getLastName(), l.getIdNumber(), null, null, l.getTaxNumber(), null, l.getGrossSalary(),
                        null, null, null, l.getBankName(), l.getBankAccountNumber(), l.getBankBranchCode(), l.getStartDate()));
                return "Employee " + created.employeeNumber() + " created";
            }
            case InputRules.LEAVER -> {
                PayEmployee e = employee(tid, l.getEmployeeId(), p.getPayClientId());
                e.terminate(l.getEndDate());
                employeeRepo.save(e);
                return "Employment ended on " + l.getEndDate();
            }
            case InputRules.CHANGE -> {
                PayEmployee e = employee(tid, l.getEmployeeId(), p.getPayClientId());
                boolean bank = l.getBankName() != null;
                changeService.submit(e, userId, l.getGrossSalary() != null ? l.getGrossSalary() : e.getGrossSalary(),
                        e.getTravelAllowance(), e.getPensionContribution(), e.getMedicalAidContribution(),
                        bank ? l.getBankName() : e.getBankName(), bank ? l.getBankAccountNumber() : e.getBankAccountNumber(),
                        bank ? l.getBankBranchCode() : e.getBankBranchCode());
                return "Held for approval in the employee changes queue";
            }
            default -> throw bad("Unknown line type.", "INVALID_INPUT_LINE");
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    private PeriodDetail toDetail(PayInputPeriod p, String clientName, LocalDate today) {
        List<PayInputLine> lines = lineRepo.findByPeriod(p.getId());
        Map<UUID, String> employeeNames = new HashMap<>();
        for (PayEmployee e : employeeRepo.findActiveByClient(p.getPayClientId())) employeeNames.put(e.getId(), e.getFullName());
        Map<UUID, String> componentNames = new HashMap<>();
        if (lines.stream().anyMatch(l -> l.getComponentId() != null)) {
            for (PayComponentResponse c : componentService.list(TenantId.of(p.getTenantId()))) componentNames.put(c.id(), c.name());
        }
        List<Line> views = lines.stream().map(l -> new Line(l.getId(), l.getLineType(), l.getStatus(), l.getEmployeeId(),
                l.getEmployeeId() == null ? null : employeeNames.getOrDefault(l.getEmployeeId(), "Former employee"),
                l.getComponentId(), l.getComponentId() == null ? null : componentNames.get(l.getComponentId()),
                l.getAmount(), l.getFirstName(), l.getLastName(), l.getIdNumber(), l.getTaxNumber(), l.getStartDate(), l.getEndDate(),
                l.getGrossSalary(), l.getBankName(), l.getBankAccountNumber(), l.getBankBranchCode(),
                l.getNote(), l.getRejectReason(), l.getAppliedNote())).toList();
        return new PeriodDetail(toPeriod(p, clientName, lines, today), views);
    }

    private Period toPeriod(PayInputPeriod p, String clientName, List<PayInputLine> lines, LocalDate today) {
        int pending = 0, accepted = 0, rejected = 0;
        for (PayInputLine l : lines) {
            switch (l.getStatus()) { case "ACCEPTED" -> accepted++; case "REJECTED" -> rejected++; default -> pending++; }
        }
        return new Period(p.getId(), p.getPayClientId(), clientName, p.getPeriodStart(), p.getPeriodEnd(), p.getPayDate(), p.getCutoffDate(),
                p.getStatus(), p.getNotes(), p.getSubmittedAt(), lines.size(), pending, accepted, rejected,
                InputRules.editProblem(p.getStatus(), p.getCutoffDate(), today) == null);
    }

    private List<Period> periods(List<PayInputPeriod> list, String clientName, LocalDate today) {
        if (list.isEmpty()) return List.of();
        Map<UUID, List<PayInputLine>> lines = lineRepo.findByPeriods(list.stream().map(PayInputPeriod::getId).toList())
                .stream().collect(Collectors.groupingBy(PayInputLine::getPeriodId));
        return list.stream().map(p -> toPeriod(p, clientName, lines.getOrDefault(p.getId(), List.of()), today)).toList();
    }

    private void requireEditable(PayInputPeriod p, LocalDate today) {
        String problem = InputRules.editProblem(p.getStatus(), p.getCutoffDate(), today);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "PERIOD_LOCKED");
    }

    private void requirePending(PayInputLine l) {
        if (!"PENDING".equals(l.getStatus())) throw new HandyFlowException("This line has already been decided.", HttpStatus.CONFLICT, "ALREADY_DECIDED");
    }

    private PayPortalAccessGrant access(UUID portalUserId, UUID clientId) {
        return grantRepo.findActiveGrant(portalUserId, clientId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this client", HttpStatus.FORBIDDEN, "NO_ACCESS"));
    }

    private PayInputPeriod ownPeriod(PayPortalAccessGrant g, UUID clientId, UUID periodId) {
        PayInputPeriod p = period(g.getTenantId(), periodId);
        if (!p.getPayClientId().equals(clientId)) throw new ResourceNotFoundException("PayInputPeriod", periodId.toString());
        return p;
    }

    private PayEmployee employee(UUID tid, UUID id, UUID clientId) {
        PayEmployee e = employeeRepo.findActiveById(tid, id).orElseThrow(() -> new HandyFlowException(
                "That employee is no longer active.", HttpStatus.CONFLICT, "EMPLOYEE_NOT_ACTIVE"));
        if (!e.getPayClientId().equals(clientId)) throw new ResourceNotFoundException("PayEmployee", id.toString());
        return e;
    }

    private PayClient client(UUID tid, UUID id) {
        return clientRepo.findActiveById(tid, id).orElseThrow(() -> new ResourceNotFoundException("PayClient", id.toString()));
    }

    private PayInputPeriod period(UUID tid, UUID id) {
        return periodRepo.findByTenantAndId(tid, id).orElseThrow(() -> new ResourceNotFoundException("PayInputPeriod", id.toString()));
    }

    private PayInputLine line(UUID tid, UUID id) {
        return lineRepo.findByTenantAndId(tid, id).orElseThrow(() -> new ResourceNotFoundException("PayInputLine", id.toString()));
    }

    private static HandyFlowException bad(String message, String code) { return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code); }

    private static String trim(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }
}
