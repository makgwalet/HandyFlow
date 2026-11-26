package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.*;
import za.co.handyflow.platform.payrollbureau.domain.rules.PaymentRules;
import za.co.handyflow.platform.payrollbureau.dto.PayPaymentDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Follows each finalised run's bank file to the bank and tracks payments the bank returned. */
@Service
@RequiredArgsConstructor
public class PayPaymentService {

    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");
    private static final int RECENT_DAYS = 60;

    private final PayRunRepository runRepo;
    private final PayClientRepository clientRepo;
    private final PayBankFileRepository fileRepo;
    private final PayPaymentReturnRepository returnRepo;
    private final PayslipRepository payslipRepo;
    private final PayEmployeeRepository employeeRepo;
    private final PayStaffDirectory staffDirectory;

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenantId, LocalDate today) {
        UUID tenant = tenantId.getValue();
        List<PayRun> runs = runRepo.findByPayDateRange(tenant, today.minusDays(365), today.plusDays(31)).stream()
                .filter(r -> "FINALISED".equals(r.getStatus())).toList();
        List<UUID> ids = runs.stream().map(PayRun::getId).toList();
        Map<UUID, PayBankFile> files = new HashMap<>();
        if (!ids.isEmpty()) fileRepo.findActiveByRuns(tenant, ids).forEach(f -> files.put(f.getPayRunId(), f));
        Map<UUID, List<PayPaymentReturn>> open = new HashMap<>();
        returnRepo.findOpen(tenant).forEach(r -> open.computeIfAbsent(r.getPayRunId(), k -> new ArrayList<>()).add(r));
        Map<UUID, PayClient> clients = new HashMap<>();
        Map<UUID, String> staff = new HashMap<>();
        staffDirectory.activeStaff(tenant).forEach(s -> staff.put(s.userId(), s.name()));

        List<Row> rows = new ArrayList<>();
        for (PayRun r : runs) {
            PayBankFile f = files.get(r.getId());
            String state = PaymentRules.state(f != null, f == null ? null : f.getPaymentStatus());
            List<PayPaymentReturn> returns = open.getOrDefault(r.getId(), List.of());
            if (!PaymentRules.listed(r.getPayDate(), state, returns.size(), today, RECENT_DAYS)) continue;
            PayClient c = clients.computeIfAbsent(r.getPayClientId(), id -> clientRepo.findActiveById(tenant, id).orElse(null));
            BigDecimal returned = returns.stream().map(PayPaymentReturn::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
            rows.add(new Row(r.getId(), r.getPayRunNumber(), r.getPayClientId(), c == null ? null : c.getTradingName(),
                    c == null ? null : c.getConsultantName(), r.getPayDate(), r.getTotalNet(),
                    f == null ? null : f.getId(), f == null ? null : f.getFileNumber(), f == null ? null : f.getPaymentCount(),
                    f == null ? null : f.getTotalAmount(), state, f == null ? null : staff.get(f.getCreatedBy()),
                    f == null ? null : f.getSentAt(), f == null ? null : f.getPaidOn(), f == null ? null : f.getBankReference(),
                    returns.size(), returned, PaymentRules.overdue(r.getPayDate(), state, today)));
        }
        // Most urgent first: overdue, then with returned payments, then by pay date.
        rows.sort(Comparator.comparing((Row x) -> !x.overdue()).thenComparing(x -> x.openReturns() == 0).thenComparing(Row::payDate));
        return new Overview(today,
                (int) rows.stream().filter(x -> PaymentRules.NO_FILE.equals(x.state())).count(),
                (int) rows.stream().filter(x -> PaymentRules.MADE.equals(x.state())).count(),
                (int) rows.stream().filter(x -> PaymentRules.SENT.equals(x.state())).count(),
                (int) rows.stream().filter(Row::overdue).count(),
                rows.stream().mapToInt(Row::openReturns).sum(), rows);
    }

    @Transactional(readOnly = true)
    public RunPayments forRun(TenantId tenantId, UUID runId) {
        UUID tenant = tenantId.getValue();
        PayRun run = run(tenantId, runId);
        PayBankFile f = activeFile(tenant, runId);
        List<Return> returns = returnRepo.findByRun(tenant, runId).stream().map(this::toReturn).toList();
        List<PayableEmployee> employees = new ArrayList<>();
        for (Payslip p : payslipRepo.findByPayRun(tenant, run.getId())) {
            String name = employeeRepo.findById(p.getPayEmployeeId()).map(PayEmployee::getFullName).orElse("Unknown");
            employees.add(new PayableEmployee(p.getPayEmployeeId(), name, p.getNetPay()));
        }
        employees.sort(Comparator.comparing(PayableEmployee::employeeName));
        return new RunPayments(runId, PaymentRules.state(f != null, f == null ? null : f.getPaymentStatus()), returns, employees);
    }

    @Transactional
    public void markSent(TenantId tenantId, UUID fileId, UUID userId, boolean admin) {
        PayBankFile f = file(tenantId, fileId);
        String problem = PaymentRules.sendProblem("ACTIVE".equals(f.getStatus()), f.getPaymentStatus(), f.getCreatedBy(), userId, admin);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_MARK_SENT");
        f.markSent(userId);
        fileRepo.save(f);
    }

    @Transactional
    public void markPaid(TenantId tenantId, UUID fileId, UUID userId, boolean admin, LocalDate paidOn, String reference) {
        PayBankFile f = file(tenantId, fileId);
        String problem = PaymentRules.paidProblem("ACTIVE".equals(f.getStatus()), f.getPaymentStatus(), f.getCreatedBy(), userId, admin,
                reference, paidOn, f.getCreatedAt().atZone(ZONE).toLocalDate(), LocalDate.now(ZONE));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_MARK_PAID");
        f.markPaid(userId, paidOn, reference);
        fileRepo.save(f);
    }

    @Transactional
    public void unsend(TenantId tenantId, UUID fileId, String reason) {
        PayBankFile f = file(tenantId, fileId);
        String problem = PaymentRules.unsendProblem(f.getPaymentStatus(), reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_TAKE_BACK");
        f.unsend();
        fileRepo.save(f);
    }

    @Transactional
    public Return recordReturn(TenantId tenantId, UUID runId, UUID userId, ReturnRequest req) {
        UUID tenant = tenantId.getValue();
        run(tenantId, runId);
        PayBankFile f = activeFile(tenant, runId);
        if (f == null) throw new HandyFlowException("This run has no bank file.", HttpStatus.BAD_REQUEST, "NO_BANK_FILE");
        Payslip slip = payslipRepo.findByPayRun(tenant, runId).stream().filter(p -> p.getPayEmployeeId().equals(req.employeeId())).findFirst().orElse(null);
        boolean open = returnRepo.findByRun(tenant, runId).stream()
                .anyMatch(r -> PaymentRules.RETURNED.equals(r.getStatus()) && r.getPayEmployeeId().equals(req.employeeId()));
        String problem = PaymentRules.returnProblem(f.getPaymentStatus(), req.reason(), slip == null ? null : slip.getNetPay(), open, slip != null);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_RECORD_RETURN");
        String name = employeeRepo.findById(req.employeeId()).map(PayEmployee::getFullName).orElse("Unknown");
        PayPaymentReturn r = returnRepo.save(PayPaymentReturn.record(tenant, runId, f.getId(), req.employeeId(), name, slip.getNetPay(), req.reason(), userId));
        return toReturn(r);
    }

    @Transactional
    public Return repay(TenantId tenantId, UUID returnId, UUID userId, LocalDate on, String reference) {
        PayPaymentReturn r = returnRepo.findByTenantAndId(tenantId.getValue(), returnId)
                .orElseThrow(() -> new ResourceNotFoundException("PayPaymentReturn", returnId.toString()));
        String problem = PaymentRules.repayProblem(r.getStatus(), reference, on, r.getReturnedAt().atZone(ZONE).toLocalDate(), LocalDate.now(ZONE));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_MARK_REPAID");
        r.repay(userId, on, reference);
        return toReturn(returnRepo.save(r));
    }

    /** Whether the signed-in user holds the bureau administrator permission. */
    public static boolean currentUserIsAdmin() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getAuthorities().stream().anyMatch(a -> "PAYROLLBUREAU_ADMIN".equals(a.getAuthority()));
    }

    private PayRun run(TenantId tenantId, UUID runId) {
        return runRepo.findByTenantAndId(tenantId.getValue(), runId).orElseThrow(() -> new ResourceNotFoundException("PayRun", runId.toString()));
    }

    private PayBankFile file(TenantId tenantId, UUID fileId) {
        return fileRepo.findByTenantAndId(tenantId.getValue(), fileId).orElseThrow(() -> new ResourceNotFoundException("PayBankFile", fileId.toString()));
    }

    private PayBankFile activeFile(UUID tenant, UUID runId) {
        return fileRepo.findByRun(tenant, runId).stream().filter(f -> "ACTIVE".equals(f.getStatus())).findFirst().orElse(null);
    }

    private Return toReturn(PayPaymentReturn r) {
        return new Return(r.getId(), r.getPayEmployeeId(), r.getEmployeeName(), r.getAmount(), r.getReason(), r.getStatus(),
                r.getReturnedAt(), r.getRepaidOn(), r.getRepaidReference());
    }
}
