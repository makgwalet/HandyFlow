package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.model.PayRunWorkflowRules;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.hr.domain.repository.HrLeaveRequestRepository;
import za.co.handyflow.platform.hr.domain.repository.HrPayRunRepository;
import za.co.handyflow.platform.hr.domain.repository.HrPayslipRepository;
import za.co.handyflow.platform.hr.dto.*;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * "My pay" and "My leave". The person is always found from the login; nothing here takes an employee id from the caller, so one employee
 * cannot reach another's record by changing an address. It reads and writes through the same services HR uses, so leave rules, balances and
 * the audit trail are the same.
 */
@Service
@RequiredArgsConstructor
public class HrSelfService {

    private final HrEmployeeRepository employeeRepo;
    private final HrPayslipRepository payslipRepo;
    private final HrPayRunRepository payRunRepo;
    private final HrLeaveRequestRepository requestRepo;
    private final PayrollService payrollService;
    private final LeaveService leaveService;

    @Transactional(readOnly = true)
    public SelfServiceDtos.Me me(TenantId tenantId, UUID userId) {
        if (userId == null) return SelfServiceDtos.Me.notLinked("Your sign-in could not be identified.");
        var found = employeeRepo.findByUserId(tenantId, userId);
        if (found.isEmpty()) return SelfServiceDtos.Me.notLinked("Your login is not linked to an employee record. Ask HR to link it.");
        HrEmployee e = found.get();
        if (!SelfServiceRules.mayUse(e.getStatus()))
            return SelfServiceDtos.Me.notLinked("Your employment has ended, so this page is closed. Ask HR for copies of your payslips and tax certificates.");
        return new SelfServiceDtos.Me(true, e.getId(), e.getFullName(), e.getEmployeeNumber(), e.getJobTitle(), null);
    }

    /** The signed-in person's employee record, or a refusal. */
    public HrEmployee own(TenantId tenantId, UUID userId) {
        var me = me(tenantId, userId);
        if (!me.linked()) throw new AccessDeniedException(me.reason());
        return employeeRepo.findActiveById(tenantId, me.employeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee", me.employeeId().toString()));
    }

    @Transactional(readOnly = true)
    public List<PayslipResponse> payslips(TenantId tenantId, UUID userId) {
        return payrollService.getEmployeePayslips(tenantId, own(tenantId, userId).getId(), true);
    }

    /** The payslip, its employee and its run, only when it is the signed-in person's own and its run is issued. Otherwise it is "not found". */
    @Transactional(readOnly = true)
    public PayslipPdfSource payslipForPdf(TenantId tenantId, UUID userId, UUID payslipId) {
        return payslipOf(tenantId, own(tenantId, userId), payslipId);
    }

    /** As above, for a caller that already knows which employee the person is (the employee portal). */
    PayslipPdfSource payslipOf(TenantId tenantId, HrEmployee emp, UUID payslipId) {
        var slip = payslipRepo.findByTenantAndId(tenantId, payslipId)
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", payslipId.toString()));
        var run = payRunRepo.findByTenantAndId(tenantId, slip.getPayRunId())
                .orElseThrow(() -> new ResourceNotFoundException("Payslip", payslipId.toString()));
        boolean own = slip.getEmployeeId().equals(emp.getId());
        if (!SelfServiceRules.mayReadOwnPayslip(own, PayRunWorkflowRules.isIssued(run.getStatus())))
            throw new ResourceNotFoundException("Payslip", payslipId.toString());
        return new PayslipPdfSource(slip, emp, run);
    }

    public record PayslipPdfSource(za.co.handyflow.platform.hr.domain.model.HrPayslip slip, HrEmployee employee,
                                   za.co.handyflow.platform.hr.domain.model.HrPayRun run) {}

    @Transactional
    public List<LeaveBalanceResponse> balances(TenantId tenantId, UUID userId, int year) {
        return leaveService.balances(tenantId, own(tenantId, userId).getId(), year == 0 ? BusinessTime.sastToday().getYear() : year);
    }

    @Transactional(readOnly = true)
    public Page<LeaveRequestResponse> requests(TenantId tenantId, UUID userId, String status, Pageable pageable) {
        return leaveService.requests(tenantId, status, pageable, SelfServiceRules.ownOnly(own(tenantId, userId).getId()));
    }

    @Transactional
    public LeaveRequestResponse submit(TenantId tenantId, UUID userId, SelfServiceDtos.LeaveRequestBody body) {
        HrEmployee emp = own(tenantId, userId);
        return leaveService.submit(tenantId, emp.getId(), new SubmitLeaveRequest(
                body.leaveType(), body.startDate(), body.endDate(), body.reason(), body.halfDay(), body.medicalCertificate()));
    }

    @Transactional
    public LeaveRequestResponse cancel(TenantId tenantId, UUID userId, UUID requestId, String reason) {
        HrEmployee emp = own(tenantId, userId);
        var req = requestRepo.findByTenantAndId(tenantId, requestId)
                .orElseThrow(() -> new ResourceNotFoundException("LeaveRequest", requestId.toString()));
        String problem = SelfServiceRules.cancelProblem(req.getEmployeeId().equals(emp.getId()), req.getStatus());
        if (problem != null) throw new AccessDeniedException(problem);
        // No held rights are passed: the person cancels as the owner of the request, never as an approver.
        return leaveService.cancel(tenantId, requestId, userId, reason, Set.of());
    }
}
