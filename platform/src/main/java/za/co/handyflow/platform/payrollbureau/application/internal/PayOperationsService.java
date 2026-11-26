package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.PayClient;
import za.co.handyflow.platform.payrollbureau.domain.model.PayDeadline;
import za.co.handyflow.platform.payrollbureau.domain.model.PayRun;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayClientRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayDeadlineRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayEmployeeRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayInputPeriodRepository;
import za.co.handyflow.platform.payrollbureau.domain.model.PayInputPeriod;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayRunRepository;
import za.co.handyflow.platform.payrollbureau.domain.rules.DashboardRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.OnboardingRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.SlaRules;
import za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.ResourceNotFoundException;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Who looks after each client, the service level promised, onboarding, and the workload that results. */
@Service
@RequiredArgsConstructor
public class PayOperationsService {

    private static final int RECENT_RUN_DAYS = 35;
    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");

    private final PayClientRepository clientRepo;
    private final PayEmployeeRepository employeeRepo;
    private final PayRunRepository runRepo;
    private final PayDeadlineRepository deadlineRepo;
    private final PayStaffDirectory staffDirectory;
    private final PayInputPeriodRepository inputPeriodRepo;

    public List<Staff> staff(TenantId tenantId) { return staffDirectory.activeStaff(tenantId.getValue()); }

    @Transactional(readOnly = true)
    public ServiceTerms service(TenantId tenantId, UUID clientId) { return toService(client(tenantId, clientId)); }

    @Transactional
    public ServiceTerms assign(TenantId tenantId, UUID clientId, AssignmentRequest req) {
        PayClient c = client(tenantId, clientId);
        if (req.consultantUserId() != null && req.consultantUserId().equals(req.reviewerUserId())) {
            throw new HandyFlowException("The consultant and the reviewer must be different people.", HttpStatus.BAD_REQUEST, "SAME_CONSULTANT_AND_REVIEWER");
        }
        List<Staff> staff = staffDirectory.activeStaff(tenantId.getValue());
        Staff consultant = pick(staff, req.consultantUserId(), "consultant");
        Staff reviewer = pick(staff, req.reviewerUserId(), "reviewer");
        c.assign(consultant == null ? null : consultant.userId(), consultant == null ? null : consultant.name(),
                reviewer == null ? null : reviewer.userId(), reviewer == null ? null : reviewer.name());
        clientRepo.save(c);
        return toService(c);
    }

    @Transactional
    public ServiceTerms setSla(TenantId tenantId, UUID clientId, SlaRequest req) {
        PayClient c = client(tenantId, clientId);
        String pkg = req.servicePackage() == null || req.servicePackage().isBlank() ? null : req.servicePackage().trim();
        c.setSla(pkg, req.inputsDays(), req.reviewDays(), req.approvalDays());
        clientRepo.save(c);
        return toService(c);
    }

    @Transactional(readOnly = true)
    public Onboarding onboarding(TenantId tenantId, UUID clientId) {
        return buildOnboarding(client(tenantId, clientId));
    }

    /** Marks onboarding finished. Missing required steps need an explicit acknowledgement, and only an administrator may give it. */
    @Transactional
    public Onboarding activate(TenantId tenantId, UUID clientId, UUID userId, boolean isAdmin, ActivateRequest req) {
        PayClient c = client(tenantId, clientId);
        if (!c.isOnboarding()) {
            throw new HandyFlowException("This client has already been activated.", HttpStatus.CONFLICT, "ALREADY_ACTIVATED");
        }
        Onboarding o = buildOnboarding(c);
        if (!o.complete()) {
            if (!req.acknowledgeIncomplete()) {
                throw new HandyFlowException("Onboarding is incomplete (" + o.summary() + "). Confirm to activate anyway.", HttpStatus.CONFLICT, "ONBOARDING_INCOMPLETE");
            }
            if (!isAdmin) {
                throw new HandyFlowException("Only an administrator can activate a client with incomplete onboarding.", HttpStatus.FORBIDDEN, "ADMIN_REQUIRED");
            }
        }
        c.activate(userId, req.note() == null || req.note().isBlank() ? null : req.note().trim());
        clientRepo.save(c);
        return buildOnboarding(c);
    }

    @Transactional(readOnly = true)
    public ClientSla clientSla(TenantId tenantId, UUID clientId, LocalDate today) {
        PayClient c = client(tenantId, clientId);
        List<RunSla> out = new ArrayList<>();
        Map<String, PayInputPeriod> inputPeriods = inputPeriods(tenantId.getValue(), today);
        for (PayRun r : runsFor(tenantId.getValue(), today)) {
            if (r.getPayClientId().equals(clientId)) out.add(runSla(c, r, today, inputPeriods));
        }
        return new ClientSla(c.getId(), c.getTradingName(), c.getServicePackage(), out);
    }

    @Transactional(readOnly = true)
    public Workload workload(TenantId tenantId, LocalDate today) {
        UUID tid = tenantId.getValue();
        List<PayClient> clients = clientRepo.findAllActive(tid, PageRequest.of(0, 2000)).getContent().stream()
                .filter(c -> !"OFFBOARDED".equals(c.getStatus())).toList();
        Map<UUID, PayClient> byId = new HashMap<>();
        for (PayClient c : clients) byId.put(c.getId(), c);
        Map<UUID, Integer> employees = new HashMap<>();
        for (Object[] row : employeeRepo.countActiveByClient(tid)) employees.put((UUID) row[0], ((Number) row[1]).intValue());
        Map<UUID, Integer> overdue = new HashMap<>();
        for (PayDeadline d : deadlineRepo.findUnfiledDueBy(tid, today.minusDays(1))) {
            if (byId.containsKey(d.getPayClientId())) overdue.merge(d.getPayClientId(), 1, Integer::sum);
        }
        Map<UUID, Integer> openRuns = new HashMap<>();
        Map<UUID, Integer> breachesByClient = new HashMap<>();
        List<Breach> breaches = new ArrayList<>();
        Map<String, PayInputPeriod> inputPeriods = inputPeriods(tid, today);
        for (PayRun r : runsFor(tid, today)) {
            PayClient c = byId.get(r.getPayClientId());
            if (c == null) continue;
            if (DashboardRules.isOpen(r.getStatus())) openRuns.merge(c.getId(), 1, Integer::sum);
            RunSla s = runSla(c, r, today, inputPeriods);
            addBreach(breaches, breachesByClient, c, r, "Inputs received", s.inputs(), s.reviewCutoff());
            addBreach(breaches, breachesByClient, c, r, "Bureau review", s.review(), s.reviewCutoff());
            addBreach(breaches, breachesByClient, c, r, "Client approval", s.approval(), s.approvalCutoff());
        }
        Map<UUID, ConsultantLoad> loads = new LinkedHashMap<>();
        int unassigned = 0, onboarding = 0;
        for (PayClient c : clients) {
            if (c.isOnboarding()) onboarding++;
            if (c.getConsultantUserId() == null) { unassigned++; continue; }
            ConsultantLoad prev = loads.get(c.getConsultantUserId());
            int emp = employees.getOrDefault(c.getId(), 0), open = openRuns.getOrDefault(c.getId(), 0),
                br = breachesByClient.getOrDefault(c.getId(), 0), od = overdue.getOrDefault(c.getId(), 0), ob = c.isOnboarding() ? 1 : 0;
            loads.put(c.getConsultantUserId(), prev == null
                    ? new ConsultantLoad(c.getConsultantUserId(), c.getConsultantName(), 1, emp, open, br, od, ob)
                    : new ConsultantLoad(prev.userId(), prev.name(), prev.clients() + 1, prev.employees() + emp, prev.openRuns() + open,
                            prev.slaBreaches() + br, prev.overdueDeadlines() + od, prev.onboardingClients() + ob));
        }
        List<ConsultantLoad> sorted = new ArrayList<>(loads.values());
        sorted.sort(Comparator.comparing(ConsultantLoad::name, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
        breaches.sort(Comparator.comparing(Breach::payDate).thenComparing(Breach::clientName));
        return new Workload(today, sorted, breaches, unassigned, onboarding);
    }

    // ---- helpers ----

    private void addBreach(List<Breach> out, Map<UUID, Integer> counts, PayClient c, PayRun r, String step, String state, LocalDate cutoff) {
        if (!SlaRules.BREACHED.equals(state)) return;
        out.add(new Breach(c.getId(), c.getTradingName(), c.getConsultantName(), r.getId(), r.getPayRunNumber(), r.getPayDate(), step, cutoff));
        counts.merge(c.getId(), 1, Integer::sum);
    }

    private List<PayRun> runsFor(UUID tid, LocalDate today) {
        Map<UUID, PayRun> all = new LinkedHashMap<>();
        for (PayRun r : runRepo.findOpen(tid)) all.put(r.getId(), r);
        for (PayRun r : runRepo.findByPayDateRange(tid, today.minusDays(RECENT_RUN_DAYS), today)) {
            if (!"REVERSED".equals(r.getStatus())) all.putIfAbsent(r.getId(), r);
        }
        return new ArrayList<>(all.values());
    }

    private Map<String, PayInputPeriod> inputPeriods(UUID tid, LocalDate today) {
        Map<String, PayInputPeriod> out = new HashMap<>();
        for (PayInputPeriod p : inputPeriodRepo.findPayDateFrom(tid, today.minusDays(RECENT_RUN_DAYS + 60L))) {
            out.put(p.getPayClientId() + "|" + p.getPeriodStart() + "|" + p.getPeriodEnd(), p);
        }
        return out;
    }

    private RunSla runSla(PayClient c, PayRun r, LocalDate today, Map<String, PayInputPeriod> inputPeriods) {
        PayInputPeriod ip = inputPeriods.get(c.getId() + "|" + r.getPeriodStart() + "|" + r.getPeriodEnd());
        SlaRules.Result res = SlaRules.evaluate(r.getPayDate(), new SlaRules.Targets(c.getSlaInputsDays(), c.getSlaReviewDays(), c.getSlaApprovalDays()),
                today, toDate(r.getApprovedAt()), c.isClientApprovalRequired(), toDate(r.getClientApprovedAt()),
                ip != null, ip == null ? null : toDate(ip.getSubmittedAt()));
        return new RunSla(r.getId(), r.getPayRunNumber(), r.getPayDate(), r.getStatus(),
                res.inputs(), res.review(), res.approval(), res.reviewCutoff(), res.approvalCutoff());
    }

    private static LocalDate toDate(Instant i) { return i == null ? null : i.atZone(ZONE).toLocalDate(); }

    private Onboarding buildOnboarding(PayClient c) {
        long active = employeeRepo.countActiveForClient(c.getId());
        long missing = employeeRepo.countMissingDetailsByClient(c.getId());
        OnboardingRules.Facts f = new OnboardingRules.Facts(
                has(c.getTradingName()), has(c.getPayeReference()), has(c.getUifReference()), has(c.getSdlReference()),
                has(c.getPayFrequency()), "MONTHLY".equals(c.getPayFrequency()) ? c.getPayDay() != null : true,
                (int) active, (int) missing, c.getConsultantUserId() != null, c.getReviewerUserId() != null,
                c.getSlaReviewDays() != null || c.getSlaInputsDays() != null || c.getSlaApprovalDays() != null);
        List<OnboardingRules.Step> steps = OnboardingRules.checklist(f);
        return new Onboarding(c.getId(), c.isOnboarding(), OnboardingRules.complete(steps), OnboardingRules.summary(steps),
                steps.stream().map(s -> new Step(s.key(), s.label(), s.required(), s.done(), s.hint())).toList());
    }

    private static boolean has(String s) { return s != null && !s.isBlank(); }

    private Staff pick(List<Staff> staff, UUID id, String role) {
        if (id == null) return null;
        return staff.stream().filter(s -> s.userId().equals(id)).findFirst()
                .orElseThrow(() -> new HandyFlowException("The chosen " + role + " is not an active user of this bureau.", HttpStatus.BAD_REQUEST, "STAFF_NOT_FOUND"));
    }

    private PayClient client(TenantId tenantId, UUID id) {
        return clientRepo.findActiveById(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("PayClient", id.toString()));
    }

    private ServiceTerms toService(PayClient c) {
        return new ServiceTerms(c.getId(), c.getConsultantUserId(), c.getConsultantName(), c.getReviewerUserId(), c.getReviewerName(),
                c.getServicePackage(), c.getSlaInputsDays(), c.getSlaReviewDays(), c.getSlaApprovalDays(),
                c.getStatus(), c.isOnboarding(), c.getActivatedAt(), c.getOnboardingNote());
    }
}
