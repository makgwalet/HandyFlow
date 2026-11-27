package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.*;
import za.co.handyflow.platform.payrollbureau.domain.rules.ReportRules;
import za.co.handyflow.platform.payrollbureau.dto.PayLeaveDtos.Balance;
import za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.ConsultantLoad;
import za.co.handyflow.platform.payrollbureau.dto.PayReportDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * The reports catalogue: payroll cost, statutory totals, leave balances, and workload with turnaround.
 * Every report is a table, so one set of columns and rows serves the screen, the CSV and the PDF.
 */
@Service
@RequiredArgsConstructor
public class PayReportService {

    private static final int MAX_RUNS = 1500;
    private static final List<String> COST_STATUSES = List.of("CALCULATED", "APPROVED", "AWAITING_CLIENT", "CLIENT_APPROVED", "FINALISED");
    private static final DateTimeFormatter D = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final PayRunRepository runRepo;
    private final PayslipRepository payslipRepo;
    private final PayClientRepository clientRepo;
    private final PayEmp201ReturnRepository returnRepo;
    private final PayLeaveService leaveService;
    private final PayOperationsService operationsService;

    public List<Info> catalogue() {
        return List.of(
                new Info("payroll-cost", "Payroll cost by client and run",
                        "Earnings, deductions, net pay and what the employer pays on top, for each run with a pay date in the range.", true, true),
                new Info("statutory-totals", "Tax and statutory totals by month",
                        "PAYE, UIF and SDL from finalised runs for each client and month, as they feed the EMP201.", true, true),
                new Info("leave-balances", "Leave balances",
                        "What each employee has earned, taken and has left, for each kind of leave.", false, true),
                new Info("workload", "Staff workload and turnaround",
                        "Each consultant's clients and open work now, and how long their runs took in the range.", true, false));
    }

    @Transactional
    public Report run(TenantId tenantId, String key, LocalDate from, LocalDate to, UUID clientId) {
        UUID tid = tenantId.getValue();
        if (clientId != null) clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        LocalDate today = LocalDate.now(ReportRules.ZONE);
        LocalDate start = from != null ? from : today.withDayOfMonth(1).minusMonths(2);
        LocalDate end = to != null ? to : today.withDayOfMonth(today.lengthOfMonth());
        switch (key) {
            case "payroll-cost": return check(start, end, () -> payrollCost(tid, start, end, clientId));
            case "statutory-totals": return check(start, end, () -> statutory(tid, start, end, clientId));
            case "leave-balances": return leave(tid, clientId, today);
            case "workload": return check(start, end, () -> workload(tid, start, end, today));
            default: throw new ResourceNotFoundException("Report", key);
        }
    }

    private Report check(LocalDate from, LocalDate to, java.util.function.Supplier<Report> build) {
        String problem = ReportRules.rangeProblem(from, to);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_REPORT_RANGE");
        return build.get();
    }

    // ---- payroll cost ----

    private Report payrollCost(UUID tid, LocalDate from, LocalDate to, UUID clientId) {
        Map<UUID, PayClient> clients = clientsById(tid);
        List<PayRun> runs = runsIn(tid, from, to).stream()
                .filter(r -> COST_STATUSES.contains(r.getStatus()) && (clientId == null || clientId.equals(r.getPayClientId()))).toList();
        List<Column> cols = List.of(col("client", "Client", "text"), col("run", "Run", "text"), col("payDate", "Pay date", "date"), col("status", "Status", "text"),
                col("employees", "Employees", "number"), col("earnings", "Earnings", "money"), col("paye", "PAYE", "money"), col("uifEmp", "UIF (employee)", "money"),
                col("deductions", "All deductions", "money"), col("net", "Net pay", "money"), col("uifEr", "UIF (employer)", "money"), col("sdl", "SDL", "money"),
                col("cost", "Cost to employer", "money"));
        List<List<Object>> rows = new ArrayList<>();
        BigDecimal[] t = zeros(8);
        int employees = 0;
        for (PayRun r : runs) {
            BigDecimal earnings = z(), paye = z(), uifEmp = z(), uifEr = z(), sdl = z(), ded = z(), net = z();
            List<Payslip> slips = payslipRepo.findByPayRun(tid, r.getId());
            for (Payslip p : slips) {
                earnings = earnings.add(n(p.getTotalEarnings())); paye = paye.add(n(p.getPayeAmount())); uifEmp = uifEmp.add(n(p.getUifEmployee()));
                uifEr = uifEr.add(n(p.getUifEmployer())); sdl = sdl.add(n(p.getSdlAmount())); ded = ded.add(n(p.getTotalDeductions())); net = net.add(n(p.getNetPay()));
            }
            BigDecimal cost = earnings.add(uifEr).add(sdl);
            rows.add(row(name(clients, r.getPayClientId()), r.getPayRunNumber(), r.getPayDate(), r.getStatus(), slips.size(), earnings, paye, uifEmp, ded, net, uifEr, sdl, cost));
            employees += slips.size();
            BigDecimal[] add = {earnings, paye, uifEmp, ded, net, uifEr, sdl, cost};
            for (int i = 0; i < add.length; i++) t[i] = t[i].add(add[i]);
        }
        List<Object> totals = runs.isEmpty() ? null : row("Total", "", null, "", employees, t[0], t[1], t[2], t[3], t[4], t[5], t[6], t[7]);
        return new Report("payroll-cost", "Payroll cost by client and run", range(from, to), cols, rows, totals,
                List.of("Runs that are still drafts or have been reversed are left out. Employees is the number of payslips, so someone paid in two runs counts twice.",
                        "Cost to employer is earnings plus employer UIF plus SDL. It does not include other employer costs such as pension or medical aid contributions."),
                java.time.Instant.now());
    }

    // ---- statutory totals ----

    private Report statutory(UUID tid, LocalDate from, LocalDate to, UUID clientId) {
        Map<UUID, PayClient> clients = clientsById(tid);
        Map<String, BigDecimal[]> sums = new TreeMap<>();
        Map<String, int[]> counts = new HashMap<>();
        Map<String, UUID> clientOf = new HashMap<>();
        Map<String, YearMonth> monthOf = new HashMap<>();
        for (PayRun r : runsIn(tid, from, to)) {
            if (!"FINALISED".equals(r.getStatus()) || (clientId != null && !clientId.equals(r.getPayClientId()))) continue;
            YearMonth m = YearMonth.from(r.getPayDate());
            String k = name(clients, r.getPayClientId()).toLowerCase(Locale.ROOT) + "|" + r.getPayClientId() + "|" + m;
            BigDecimal[] s = sums.computeIfAbsent(k, x -> zeros(5));
            clientOf.put(k, r.getPayClientId()); monthOf.put(k, m);
            counts.computeIfAbsent(k, x -> new int[1])[0]++;
            for (Payslip p : payslipRepo.findByPayRun(tid, r.getId())) {
                s[0] = s[0].add(n(p.getTotalEarnings())); s[1] = s[1].add(n(p.getPayeAmount())); s[2] = s[2].add(n(p.getUifEmployee()));
                s[3] = s[3].add(n(p.getUifEmployer())); s[4] = s[4].add(n(p.getSdlAmount()));
            }
        }
        List<Column> cols = List.of(col("client", "Client", "text"), col("month", "Month", "text"), col("runs", "Runs", "number"), col("remuneration", "Remuneration", "money"),
                col("paye", "PAYE", "money"), col("uifEmp", "UIF (employee)", "money"), col("uifEr", "UIF (employer)", "money"), col("sdl", "SDL", "money"),
                col("payable", "Total before ETI", "money"), col("emp201", "EMP201", "text"));
        List<List<Object>> rows = new ArrayList<>();
        BigDecimal[] t = zeros(6);
        for (Map.Entry<String, BigDecimal[]> e : sums.entrySet()) {
            BigDecimal[] s = e.getValue();
            BigDecimal payable = s[1].add(s[2]).add(s[3]).add(s[4]);
            YearMonth m = monthOf.get(e.getKey());
            PayEmp201Return ret = returnRepo.findByMonth(tid, clientOf.get(e.getKey()), m.atDay(1)).orElse(null);
            String status = ret == null ? "Not prepared" : ret.isFiled() ? "Filed" : "Prepared, not filed";
            rows.add(row(name(clients, clientOf.get(e.getKey())), m.toString(), counts.get(e.getKey())[0], s[0], s[1], s[2], s[3], s[4], payable, status));
            BigDecimal[] add = {s[0], s[1], s[2], s[3], s[4], payable};
            for (int i = 0; i < add.length; i++) t[i] = t[i].add(add[i]);
        }
        List<Object> totals = rows.isEmpty() ? null : row("Total", "", null, t[0], t[1], t[2], t[3], t[4], t[5], "");
        return new Report("statutory-totals", "Tax and statutory totals by month", range(from, to), cols, rows, totals,
                List.of("Only finalised runs count, grouped by the month of the pay date, the same way the EMP201 is prepared.",
                        "Total before ETI is PAYE plus both UIF amounts plus SDL. Any ETI claim reduces what is paid to SARS; see the EMP201 itself.",
                        "These are recalculated from the payslips. A filed EMP201 keeps the figures it was filed with, which this report does not read."),
                java.time.Instant.now());
    }

    // ---- leave balances ----

    private Report leave(UUID tid, UUID clientId, LocalDate today) {
        List<PayClient> clients = clientId != null ? List.of(clientRepo.findActiveById(tid, clientId).orElseThrow())
                : clientRepo.findAllActive(tid, PageRequest.of(0, 2000)).getContent().stream().filter(c -> !"OFFBOARDED".equals(c.getStatus())).toList();
        List<Column> cols = List.of(col("client", "Client", "text"), col("employee", "Employee", "text"), col("leave", "Leave", "text"), col("earned", "Earned", "number"),
                col("adjusted", "Adjusted", "number"), col("taken", "Taken", "number"), col("waiting", "Waiting", "number"), col("balance", "Balance", "number"));
        List<List<Object>> rows = new ArrayList<>();
        for (PayClient c : clients) {
            for (Balance b : leaveService.balancesFor(TenantId.of(tid), c.getId())) {
                rows.add(row(c.getTradingName(), b.employeeName(), b.leaveTypeName(), b.accrued(), b.adjustments(), b.taken(), b.pending(), b.balance()));
            }
        }
        return new Report("leave-balances", "Leave balances", "As at " + today.format(D), cols, rows, null,
                List.of("Leave is earned a twelfth of the yearly days for each completed month of service. Approved leave in the future already counts as taken."),
                java.time.Instant.now());
    }

    // ---- workload and turnaround ----

    private Report workload(UUID tid, LocalDate from, LocalDate to, LocalDate today) {
        Map<UUID, PayClient> clients = clientsById(tid);
        Map<UUID, List<PayRun>> byConsultant = new HashMap<>();
        for (PayRun r : runsIn(tid, from, to)) {
            PayClient c = clients.get(r.getPayClientId());
            if (c == null || c.getConsultantUserId() == null || !"FINALISED".equals(r.getStatus())) continue;
            byConsultant.computeIfAbsent(c.getConsultantUserId(), k -> new ArrayList<>()).add(r);
        }
        List<Column> cols = List.of(col("consultant", "Consultant", "text"), col("clients", "Clients", "number"), col("employees", "Employees", "number"),
                col("open", "Open runs now", "number"), col("breaches", "SLA breaches now", "number"), col("overdue", "Overdue deadlines now", "number"),
                col("finalised", "Runs finalised in range", "number"), col("prep", "Days to approve", "days"), col("clientWait", "Days waiting for client", "days"),
                col("late", "Finalised after pay date", "number"));
        List<List<Object>> rows = new ArrayList<>();
        for (ConsultantLoad l : operationsService.workload(TenantId.of(tid), today).consultants()) {
            List<PayRun> runs = byConsultant.getOrDefault(l.userId(), List.of());
            List<BigDecimal> prep = new ArrayList<>(), wait = new ArrayList<>();
            int late = 0;
            for (PayRun r : runs) {
                prep.add(ReportRules.days(r.getCreatedAt(), r.getApprovedAt()));
                wait.add(ReportRules.days(r.getSentToClientAt(), r.getClientApprovedAt()));
                if (ReportRules.finalisedLate(r.getFinalisedAt(), r.getPayDate())) late++;
            }
            rows.add(row(l.name(), l.clients(), l.employees(), l.openRuns(), l.slaBreaches(), l.overdueDeadlines(), runs.size(),
                    ReportRules.average(prep), ReportRules.average(wait), late));
        }
        return new Report("workload", "Staff workload and turnaround", range(from, to) + " (turnaround); the open-work columns are as at " + today.format(D), cols, rows, null,
                List.of("Turnaround covers runs finalised in the range, by pay date, for the clients the consultant looks after now. If a client changed hands, past runs count for the current consultant.",
                        "Days to approve is from when the run was created to when the bureau approved it. Days waiting for client only counts runs that were sent to the client. A blank means no run had the dates.",
                        "Deadlines met is not measured here: the filing deadlines do not record when they were filed."),
                java.time.Instant.now());
    }

    // ---- helpers ----

    private List<PayRun> runsIn(UUID tid, LocalDate from, LocalDate to) {
        List<PayRun> runs = runRepo.findByPayDateRange(tid, from, to);
        if (runs.size() > MAX_RUNS) {
            throw new HandyFlowException("That range has more than " + MAX_RUNS + " runs. Choose a shorter range or one client.", HttpStatus.BAD_REQUEST, "REPORT_TOO_BIG");
        }
        return runs;
    }

    private Map<UUID, PayClient> clientsById(UUID tid) {
        Map<UUID, PayClient> m = new HashMap<>();
        clientRepo.findAllActive(tid, PageRequest.of(0, 2000)).getContent().forEach(c -> m.put(c.getId(), c));
        return m;
    }

    private static String name(Map<UUID, PayClient> clients, UUID id) { PayClient c = clients.get(id); return c == null ? "Unknown client" : c.getTradingName(); }
    private static String range(LocalDate from, LocalDate to) { return "Pay dates " + from.format(D) + " to " + to.format(D); }
    private static Column col(String key, String label, String type) { return new Column(key, label, type); }
    private static List<Object> row(Object... cells) { return new ArrayList<>(Arrays.asList(cells)); }
    private static BigDecimal z() { return BigDecimal.ZERO.setScale(2); }
    private static BigDecimal n(BigDecimal v) { return v == null ? z() : v; }
    private static BigDecimal[] zeros(int n) { BigDecimal[] a = new BigDecimal[n]; Arrays.fill(a, z()); return a; }
}
