package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.*;
import za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.SelfServiceRules;
import za.co.handyflow.platform.payrollbureau.dto.PayEmployeeAccessDtos.*;
import za.co.handyflow.platform.payrollbureau.dto.PayEmp501Dtos.CertificateResponse;
import za.co.handyflow.platform.payrollbureau.dto.PayLeaveDtos.ClientLeave;
import za.co.handyflow.platform.payrollbureau.dto.PayLeaveDtos.LeaveRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

/**
 * What a signed-in employee can see and do. Every call starts from the employee's own access, so the employee, client and tenant
 * always come from there and never from anything the request says: an employee cannot reach anyone else's records.
 */
@Service
@RequiredArgsConstructor
public class PayEmployeeSelfService {

    private final PayEmployeeAccessRepository accessRepo;
    private final PayEmployeeRepository employeeRepo;
    private final PayClientRepository clientRepo;
    private final PayslipRepository payslipRepo;
    private final PayCertificateReleaseRepository releaseRepo;
    private final PayEmployeeChangeRequestRepository changeRepo;
    private final PayEmployeeChangeService changeService;
    private final PayrollBureauService bureauService;
    private final PayDocumentService documentService;
    private final Emp501Service emp501Service;
    private final PayLeaveService leaveService;

    @Transactional(readOnly = true)
    public List<MyAccess> mine(UUID portalUserId) {
        List<MyAccess> out = new ArrayList<>();
        for (PayEmployeeAccess a : accessRepo.findActiveByUser(portalUserId)) {
            PayEmployee e = employeeRepo.findActiveById(a.getTenantId(), a.getPayEmployeeId()).orElse(null);
            PayClient c = clientRepo.findActiveById(a.getTenantId(), a.getPayClientId()).orElse(null);
            if (e == null || c == null) continue;
            out.add(new MyAccess(a.getId(), e.getFullName(), c.getTradingName()));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public List<MyPayslip> payslips(UUID portalUserId, UUID accessId) {
        PayEmployeeAccess a = access(portalUserId, accessId);
        List<MyPayslip> out = new ArrayList<>();
        for (Object[] row : payslipRepo.findFinalisedForEmployee(a.getTenantId(), a.getPayEmployeeId())) {
            Payslip p = (Payslip) row[0];
            PayRun r = (PayRun) row[1];
            out.add(new MyPayslip(p.getId(), r.getId(), r.getPayRunNumber(), r.getPeriodStart(), r.getPeriodEnd(), r.getPayDate(),
                    p.getTotalEarnings(), p.getTotalDeductions(), p.getNetPay()));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public byte[] payslipPdf(UUID portalUserId, UUID accessId, UUID payslipId) {
        PayEmployeeAccess a = access(portalUserId, accessId);
        for (Object[] row : payslipRepo.findFinalisedForEmployee(a.getTenantId(), a.getPayEmployeeId())) {
            Payslip p = (Payslip) row[0];
            if (p.getId().equals(payslipId)) return bureauService.generatePayslipPdf(TenantId.of(a.getTenantId()), p.getPayRunId(), p.getId());
        }
        throw notFound();
    }

    @Transactional(readOnly = true)
    public List<MyCertificate> certificates(UUID portalUserId, UUID accessId) {
        PayEmployeeAccess a = access(portalUserId, accessId);
        List<MyCertificate> out = new ArrayList<>();
        for (PayCertificateRelease r : releaseRepo.findByClient(a.getTenantId(), a.getPayClientId())) {
            CertificateResponse c = certificateOf(a, r.getPeriod(), r.getTaxYear());
            if (c != null && !c.blocked()) out.add(new MyCertificate(r.getPeriod(), r.getTaxYear(), c.type(), r.getReleasedAt()));
        }
        return out;
    }

    @Transactional(readOnly = true)
    public byte[] certificatePdf(UUID portalUserId, UUID accessId, String period, int taxYear) {
        PayEmployeeAccess a = access(portalUserId, accessId);
        String p = period == null ? "" : period.toUpperCase();
        if (releaseRepo.find(a.getTenantId(), a.getPayClientId(), p, taxYear).isEmpty()) throw notFound();
        CertificateResponse c = certificateOf(a, p, taxYear);
        if (c == null || c.blocked()) throw notFound();
        return documentService.taxCertificateCopy(TenantId.of(a.getTenantId()), a.getPayClientId(), a.getPayEmployeeId(), p, taxYear);
    }

    @Transactional
    public ClientLeave leave(UUID portalUserId, UUID accessId) {
        PayEmployeeAccess a = access(portalUserId, accessId);
        return leaveService.forEmployee(a.getTenantId(), a.getPayClientId(), a.getPayEmployeeId());
    }

    @Transactional
    public LeaveRequest askLeave(UUID portalUserId, UUID accessId, LeaveAsk ask) {
        PayEmployeeAccess a = access(portalUserId, accessId);
        if (ask.leaveTypeId() == null) throw new HandyFlowException("Choose the kind of leave.", HttpStatus.BAD_REQUEST, "INVALID_LEAVE_REQUEST");
        return leaveService.employeeRequest(a.getTenantId(), a.getPayClientId(), a.getPayEmployeeId(), portalUserId, ask.leaveTypeId(), ask.startDate(), ask.endDate(), ask.note());
    }

    @Transactional
    public LeaveRequest withdrawLeave(UUID portalUserId, UUID accessId, UUID requestId) {
        PayEmployeeAccess a = access(portalUserId, accessId);
        return leaveService.employeeWithdraw(a.getTenantId(), a.getPayClientId(), a.getPayEmployeeId(), portalUserId, requestId);
    }

    @Transactional(readOnly = true)
    public MyBank bank(UUID portalUserId, UUID accessId) {
        PayEmployeeAccess a = access(portalUserId, accessId);
        PayEmployee e = employee(a);
        PayEmployeeChangeRequest pending = changeRepo.findPendingForEmployee(a.getTenantId(), e.getId()).orElse(null);
        return new MyBank(e.getBankName(), DesignRules.maskAccount(e.getBankAccountNumber()), e.getBankBranchCode(), pending != null, pending == null ? null : pending.getRequestedAt());
    }

    /** Asks for new bank details. Nothing changes until bureau staff approve it, the same way a bank change from the client does. Pay stays as it is. */
    @Transactional
    public MyBank askBankChange(UUID portalUserId, UUID accessId, BankChangeRequest req) {
        PayEmployeeAccess a = access(portalUserId, accessId);
        String problem = SelfServiceRules.bankProblem(req.bankName(), req.accountNumber(), req.branchCode());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_BANK_DETAILS");
        PayEmployee e = employee(a);
        String name = req.bankName().trim(), account = req.accountNumber().trim(), branch = req.branchCode().trim();
        if (name.equals(e.getBankName()) && account.equals(e.getBankAccountNumber()) && branch.equals(e.getBankBranchCode())) {
            throw new HandyFlowException("Those are the bank details already on file.", HttpStatus.BAD_REQUEST, "NO_CHANGE");
        }
        if (changeRepo.findPendingForEmployee(a.getTenantId(), e.getId()).isPresent()) {
            throw new HandyFlowException("You already have a bank change waiting to be checked.", HttpStatus.CONFLICT, "CHANGE_PENDING");
        }
        changeService.submit(e, portalUserId, e.getGrossSalary(), e.getTravelAllowance(), e.getPensionContribution(), e.getMedicalAidContribution(), name, account, branch);
        return bank(portalUserId, accessId);
    }

    private CertificateResponse certificateOf(PayEmployeeAccess a, String period, int taxYear) {
        try {
            return emp501Service.build(TenantId.of(a.getTenantId()), a.getPayClientId(), period, taxYear).certificates().stream()
                    .filter(c -> a.getPayEmployeeId().equals(c.employeeId())).findFirst().orElse(null);
        } catch (HandyFlowException e) {
            return null; // no runs in that period, so nothing to show
        }
    }

    /** The employee's own live access, or a refusal that says nothing about whether anyone else's exists. */
    private PayEmployeeAccess access(UUID portalUserId, UUID accessId) {
        PayEmployeeAccess a = accessRepo.findActiveForUser(accessId, portalUserId)
                .orElseThrow(() -> new HandyFlowException("You don't have access to this", HttpStatus.FORBIDDEN, "NO_ACCESS"));
        employee(a);
        return a;
    }

    private PayEmployee employee(PayEmployeeAccess a) {
        return employeeRepo.findActiveById(a.getTenantId(), a.getPayEmployeeId())
                .orElseThrow(() -> new HandyFlowException("You don't have access to this", HttpStatus.FORBIDDEN, "NO_ACCESS"));
    }

    private HandyFlowException notFound() { return new HandyFlowException("That was not found.", HttpStatus.NOT_FOUND, "NOT_FOUND"); }
}
