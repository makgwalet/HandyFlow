package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.*;
import za.co.handyflow.platform.payrollbureau.domain.rules.DashboardRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.RunLifecycleRules;
import za.co.handyflow.platform.payrollbureau.dto.PayBureauDashboardDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

/** Bureau-wide read models: the dashboard and the cross-client run, deadline and fee-note lists. Reads only. */
@Service
@RequiredArgsConstructor
public class PayBureauDashboardService {

    private static final int MONTHS = 6;
    private static final int LIST_LIMIT = 500;

    private final PayClientRepository clientRepo;
    private final PayEmployeeRepository employeeRepo;
    private final PayRunRepository runRepo;
    private final PayDeadlineRepository deadlineRepo;
    private final PayFeeNoteRepository feeNoteRepo;
    private final PayBureauProfileRepository profileRepo;

    @Transactional(readOnly = true)
    public Dashboard dashboard(TenantId tenantId, LocalDate today) {
        UUID tid = tenantId.getValue();
        YearMonth thisMonth = YearMonth.from(today);
        List<PayClient> clients = activeClients(tid);
        Map<UUID, PayClient> byId = clients.stream().collect(Collectors.toMap(PayClient::getId, c -> c));
        Map<UUID, Integer> employeeCounts = new HashMap<>();
        for (Object[] row : employeeRepo.countActiveByClient(tid)) employeeCounts.put((UUID) row[0], ((Number) row[1]).intValue());
        BigDecimal costPerPayslip = profileRepo.findByTenantId(tid).map(PayBureauProfile::getCostPerPayslip).orElse(BigDecimal.ZERO);

        // Runs: the last MONTHS months plus the month before (for the change figure), and any run still open.
        List<YearMonth> months = DashboardRules.monthsEndingAt(thisMonth, MONTHS);
        LocalDate from = months.get(0).minusMonths(1).atDay(1);
        List<PayRun> runs = runRepo.findByPayDateRange(tid, from, thisMonth.atEndOfMonth());
        List<PayRun> open = runRepo.findOpen(tid);

        BigDecimal payrollThis = BigDecimal.ZERO, payrollLast = BigDecimal.ZERO;
        int completed = 0, inProgress = 0;
        Map<YearMonth, Integer> payslipsByMonth = new HashMap<>();
        Set<UUID> clientsWithRunThisMonth = new HashSet<>();
        Map<UUID, PayRun> latestRun = new HashMap<>();
        for (PayRun r : runs) {
            YearMonth m = YearMonth.from(r.getPayDate());
            if (RunLifecycleRules.FINALISED.equals(r.getStatus())) {
                BigDecimal gross = r.getTotalGross() == null ? BigDecimal.ZERO : r.getTotalGross();
                if (m.equals(thisMonth)) payrollThis = payrollThis.add(gross);
                if (m.equals(thisMonth.minusMonths(1))) payrollLast = payrollLast.add(gross);
                payslipsByMonth.merge(m, r.getEmployeeCount() == null ? 0 : r.getEmployeeCount(), Integer::sum);
            }
            if (m.equals(thisMonth) && !"REVERSED".equals(r.getStatus())) {
                clientsWithRunThisMonth.add(r.getPayClientId());
                if (RunLifecycleRules.FINALISED.equals(r.getStatus())) completed++;
                else if (DashboardRules.isOpen(r.getStatus())) inProgress++;
            }
            if (!"REVERSED".equals(r.getStatus())) latestRun.merge(r.getPayClientId(), r, (a, b) -> a.getPayDate().isAfter(b.getPayDate()) ? a : b);
        }
        for (PayRun r : open) {
            if (YearMonth.from(r.getPayDate()).equals(thisMonth)) continue; // already counted above
            clientsWithRunThisMonth.add(r.getPayClientId());
        }
        int withoutRun = (int) clients.stream().filter(c -> !clientsWithRunThisMonth.contains(c.getId())).count();

        // Fee notes
        LocalDate yearAgo = thisMonth.minusMonths(11).atDay(1);
        List<PayFeeNote> billed = feeNoteRepo.findBilledInRange(tid, yearAgo, today);
        Map<YearMonth, BigDecimal> revenueByMonth = new HashMap<>();
        Map<UUID, BigDecimal> revenueByClient = new HashMap<>();
        for (PayFeeNote f : billed) {
            revenueByMonth.merge(YearMonth.from(f.getInvoiceDate()), f.getSubtotal(), BigDecimal::add);
            revenueByClient.merge(f.getPayClientId(), f.getSubtotal(), BigDecimal::add);
        }
        List<MonthRow> monthRows = new ArrayList<>();
        for (YearMonth m : months) {
            BigDecimal revenue = revenueByMonth.getOrDefault(m, BigDecimal.ZERO);
            BigDecimal cost = costPerPayslip.multiply(BigDecimal.valueOf(payslipsByMonth.getOrDefault(m, 0))).setScale(2, java.math.RoundingMode.HALF_UP);
            monthRows.add(new MonthRow(m.toString(), revenue.setScale(2, java.math.RoundingMode.HALF_UP), cost, revenue.subtract(cost).setScale(2, java.math.RoundingMode.HALF_UP)));
        }
        List<PayFeeNote> outstanding = feeNoteRepo.findOutstanding(tid);
        int overdueNotes = 0;
        BigDecimal overdueAmount = BigDecimal.ZERO;
        for (PayFeeNote f : outstanding) {
            if (f.getDueDate().isBefore(today)) { overdueNotes++; overdueAmount = overdueAmount.add(f.balance()); }
        }

        // Deadlines
        List<PayDeadline> unfiled = deadlineRepo.findUnfiledDueBy(tid, today.plusDays(45));
        List<DeadlineRow> upcoming = new ArrayList<>();
        Map<UUID, Integer> overdueByClient = new HashMap<>();
        int overdueDeadlines = 0;
        for (PayDeadline d : unfiled) {
            if (!byId.containsKey(d.getPayClientId())) continue;
            if (d.getAdjustedDueDate().isBefore(today)) { overdueDeadlines++; overdueByClient.merge(d.getPayClientId(), 1, Integer::sum); }
            if (upcoming.size() < 6) upcoming.add(deadlineRow(d, byId, today));
        }
        List<PayDeadline> pastYear = deadlineRepo.findDueBetween(tid, today.minusYears(1), today.minusDays(1));
        int due = 0, onTime = 0;
        for (PayDeadline d : pastYear) {
            if (!byId.containsKey(d.getPayClientId())) continue;
            due++;
            if ("FILED".equals(d.getStatus()) && d.getFiledDate() != null && !d.getFiledDate().isAfter(d.getAdjustedDueDate())) onTime++;
        }

        // Attention + client table
        int awaitingClient = 0, openPast = 0;
        Map<UUID, Integer> openPastByClient = new HashMap<>();
        for (PayRun r : open) {
            if ("AWAITING_CLIENT".equals(r.getStatus())) awaitingClient++;
            if (r.getPayDate().isBefore(today)) { openPast++; openPastByClient.merge(r.getPayClientId(), 1, Integer::sum); }
        }
        int unbilled = unbilledFinalisedRuns(tid, runs, byId.keySet());

        List<ClientRow> rows = new ArrayList<>();
        for (PayClient c : clients) {
            PayRun last = latestRun.get(c.getId());
            rows.add(new ClientRow(c.getId(), c.getTradingName(), c.getPayFrequency(), employeeCounts.getOrDefault(c.getId(), 0),
                    last == null ? null : last.getPayDate(), last == null ? null : last.getStatus(),
                    revenueByClient.getOrDefault(c.getId(), BigDecimal.ZERO).setScale(2, java.math.RoundingMode.HALF_UP),
                    DashboardRules.health(overdueByClient.getOrDefault(c.getId(), 0), openPastByClient.getOrDefault(c.getId(), 0))));
        }
        int newClients = (int) clients.stream().filter(c -> c.getOnboardedAt() != null && YearMonth.from(c.getOnboardedAt()).equals(thisMonth)).count();
        int employees = employeeCounts.entrySet().stream().filter(e -> byId.containsKey(e.getKey())).mapToInt(Map.Entry::getValue).sum();

        return new Dashboard(today, clients.size(), newClients, employees,
                payrollThis, payrollLast, DashboardRules.changePercent(payrollThis, payrollLast),
                completed, inProgress, withoutRun,
                DashboardRules.complianceRate(onTime, due), due,
                new Attention(awaitingClient, openPast, unbilled, overdueNotes, overdueAmount, overdueDeadlines),
                upcoming, monthRows, rows);
    }

    @Transactional(readOnly = true)
    public List<RunRow> runs(TenantId tenantId, LocalDate from, LocalDate to, String status) {
        checkPeriod(from, to);
        UUID tid = tenantId.getValue();
        Map<UUID, PayClient> byId = activeClients(tid).stream().collect(Collectors.toMap(PayClient::getId, c -> c));
        List<PayRun> runs = runRepo.findByPayDateRange(tid, from, to).stream()
                .filter(r -> byId.containsKey(r.getPayClientId()))
                .filter(r -> status == null || status.isBlank() || status.equals(r.getStatus()))
                .limit(LIST_LIMIT).toList();
        Set<UUID> billedIds = new HashSet<>();
        List<UUID> finalisedIds = runs.stream().filter(r -> RunLifecycleRules.FINALISED.equals(r.getStatus())).map(PayRun::getId).toList();
        if (!finalisedIds.isEmpty()) billedIds.addAll(feeNoteRepo.findBilledRunIds(tid, finalisedIds));
        return runs.stream().map(r -> new RunRow(r.getId(), r.getPayClientId(), byId.get(r.getPayClientId()).getTradingName(), r.getPayRunNumber(),
                r.getPeriodStart(), r.getPeriodEnd(), r.getPayDate(), r.getStatus(), r.getEmployeeCount() == null ? 0 : r.getEmployeeCount(),
                r.getTotalGross(), r.getTotalNet(), billedIds.contains(r.getId()))).toList();
    }

    @Transactional(readOnly = true)
    public List<DeadlineRow> deadlines(TenantId tenantId, LocalDate from, LocalDate to, LocalDate today) {
        checkPeriod(from, to);
        UUID tid = tenantId.getValue();
        Map<UUID, PayClient> byId = activeClients(tid).stream().collect(Collectors.toMap(PayClient::getId, c -> c));
        return deadlineRepo.findDueBetween(tid, from, to).stream()
                .filter(d -> byId.containsKey(d.getPayClientId()))
                .limit(LIST_LIMIT).map(d -> deadlineRow(d, byId, today)).toList();
    }

    @Transactional(readOnly = true)
    public List<FeeNoteRow> feeNotes(TenantId tenantId, LocalDate from, LocalDate to, LocalDate today) {
        checkPeriod(from, to);
        UUID tid = tenantId.getValue();
        Map<UUID, PayClient> byId = activeClients(tid).stream().collect(Collectors.toMap(PayClient::getId, c -> c));
        return feeNoteRepo.findInvoicedBetween(tid, from, to).stream()
                .filter(f -> byId.containsKey(f.getPayClientId()))
                .limit(LIST_LIMIT)
                .map(f -> new FeeNoteRow(f.getId(), f.getPayClientId(), byId.get(f.getPayClientId()).getTradingName(), f.getInvoiceNumber(),
                        f.getInvoiceDate(), f.getDueDate(), f.getTotal(), f.balance(), f.getStatus(),
                        List.of("SENT", "PARTIAL", "OVERDUE").contains(f.getStatus()) && f.getDueDate().isBefore(today))).toList();
    }

    private int unbilledFinalisedRuns(UUID tid, List<PayRun> recentRuns, Set<UUID> activeClientIds) {
        List<UUID> finalised = recentRuns.stream()
                .filter(r -> RunLifecycleRules.FINALISED.equals(r.getStatus()) && activeClientIds.contains(r.getPayClientId()))
                .map(PayRun::getId).toList();
        if (finalised.isEmpty()) return 0;
        Set<UUID> billed = new HashSet<>(feeNoteRepo.findBilledRunIds(tid, finalised));
        return (int) finalised.stream().filter(id -> !billed.contains(id)).count();
    }

    private DeadlineRow deadlineRow(PayDeadline d, Map<UUID, PayClient> byId, LocalDate today) {
        PayClient c = byId.get(d.getPayClientId());
        return new DeadlineRow(d.getId(), d.getPayClientId(), c == null ? "" : c.getTradingName(), d.getDeadlineType(), d.getPeriodYear(),
                d.getPeriodMonth(), d.getAdjustedDueDate(), d.getStatus(), ChronoUnit.DAYS.between(today, d.getAdjustedDueDate()));
    }

    private List<PayClient> activeClients(UUID tid) {
        return clientRepo.findAllActive(tid, PageRequest.of(0, 2000)).getContent().stream()
                .filter(c -> !"OFFBOARDED".equals(c.getStatus())).toList();
    }

    private void checkPeriod(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from)) throw new HandyFlowException("Choose a valid period.", HttpStatus.BAD_REQUEST, "INVALID_PERIOD");
        if (ChronoUnit.DAYS.between(from, to) > 800) throw new HandyFlowException("The period is too long.", HttpStatus.BAD_REQUEST, "PERIOD_TOO_LONG");
    }
}
