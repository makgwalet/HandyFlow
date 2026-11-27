package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayClientRepository;
import za.co.handyflow.platform.payrollbureau.domain.repository.PayEmployeeRepository;
import za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules;
import za.co.handyflow.platform.payrollbureau.domain.rules.DesignRules.Design;
import za.co.handyflow.platform.payrollbureau.dto.PayDesignDtos.DesignRequest;
import za.co.handyflow.platform.payrollbureau.dto.PayEmp501Dtos.CertificateResponse;
import za.co.handyflow.platform.payrollbureau.dto.PayEmp501Dtos.LineResponse;
import za.co.handyflow.platform.payrollbureau.dto.PayEmp501Dtos.FindingResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Designed documents that are not payslips of a real run: the tax certificate copy, and previews of a design before it is saved. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayDocumentService {

    private final PayClientRepository clientRepo;
    private final PayEmployeeRepository employeeRepo;
    private final PayDesignService designService;
    private final Emp501Service emp501Service;
    private final PayBureauPayslipPdfGenerator payslipPdf;
    private final PayTaxCertificatePdfGenerator certificatePdf;
    private final EvidenceFacade evidenceFacade;

    /** The employee copy of one certificate from the EMP501 working figures, in the client's saved design. Refused while the certificate is blocked. */
    @Transactional(readOnly = true)
    public byte[] taxCertificateCopy(TenantId tenantId, UUID clientId, UUID employeeId, String period, int taxYear) {
        UUID tid = tenantId.getValue();
        PayClient client = client(tid, clientId);
        CertificateResponse cert = emp501Service.build(tenantId, clientId, period, taxYear).certificates().stream()
                .filter(c -> employeeId.equals(c.employeeId())).findFirst()
                .orElseThrow(() -> new HandyFlowException("That employee has no certificate for this period.", HttpStatus.NOT_FOUND, "NO_CERTIFICATE"));
        if (cert.blocked()) {
            String why = cert.findings().stream().filter(f -> "BLOCK".equals(f.severity())).map(FindingResponse::message).findFirst().orElse("It has a problem to fix first.");
            throw new HandyFlowException("This certificate cannot be printed yet. " + why, HttpStatus.BAD_REQUEST, "CERTIFICATE_BLOCKED");
        }
        PayEmployee emp = employeeRepo.findActiveById(tid, employeeId).orElse(null);
        return certificatePdf.generate(cert, client, emp, periodLabel(period, taxYear), logo(tenantId, client), designService.designFor(tid, clientId));
    }

    /** A sample payslip in the design from the screen, which may not be saved yet. Uses invented figures, never a real employee's. */
    @Transactional(readOnly = true)
    public byte[] previewPayslip(TenantId tenantId, UUID clientId, DesignRequest req) {
        UUID tid = tenantId.getValue();
        PayClient client = client(tid, clientId);
        Design design = designService.validate(req);
        PayEmployee emp = PayEmployee.create(tid, clientId, "EMP0001", "Sample", "Employee", LocalDate.of(2024, 3, 1), new BigDecimal("25000.00"));
        emp.setBankDetails("Sample Bank", "62001234567", "250655");
        PayRun run = PayRun.create(tid, clientId, "PREVIEW", LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), LocalDate.of(2026, 11, 25), 2027);
        Payslip slip = samplePayslip(tid, run.getId(), emp.getId());
        return payslipPdf.generate(slip, emp, run, client, logo(tenantId, client), List.of(), design,
                List.of("Annual leave: 7.5 days", "Sick leave: 10 days"));
    }

    /** A sample tax certificate copy in the design from the screen. */
    @Transactional(readOnly = true)
    public byte[] previewCertificate(TenantId tenantId, UUID clientId, DesignRequest req) {
        UUID tid = tenantId.getValue();
        PayClient client = client(tid, clientId);
        Design design = designService.validate(req);
        PayEmployee emp = PayEmployee.create(tid, clientId, "EMP0001", "Sample", "Employee", LocalDate.of(2024, 3, 1), new BigDecimal("25000.00"));
        emp.setIdNumber("0000000000000");
        emp.setTaxNumber("0000000000");
        CertificateResponse sample = new CertificateResponse(emp.getId(), "Sample Employee", "IRP5",
                List.of(new LineResponse("3601", new BigDecimal("300000.00"))), List.of(new LineResponse("4001", new BigDecimal("12000.00"))),
                BigDecimal.ZERO.setScale(2), new BigDecimal("300000.00"), new BigDecimal("42000.00"), new BigDecimal("3600.00"),
                new BigDecimal("3000.00"), new BigDecimal("48600.00"), false, List.of());
        return certificatePdf.generate(sample, client, emp, "Sample figures: not a real employee", logo(tenantId, client), design);
    }

    private static Payslip samplePayslip(UUID tid, UUID runId, UUID empId) {
        return Payslip.create(tid, runId, empId, new BigDecimal("25000.00"), new BigDecimal("0.00"), new BigDecimal("3100.00"), new BigDecimal("177.12"),
                new BigDecimal("177.12"), new BigDecimal("250.00"), new BigDecimal("0.00"), new BigDecimal("0.00"), new BigDecimal("25000.00"), 2027);
    }

    private static String periodLabel(String period, int taxYear) {
        return ("INTERIM".equals(period) ? "Interim, March to August " : "Tax year ending February ") + (taxYear - ("INTERIM".equals(period) ? 1 : 0));
    }

    private PayClient client(UUID tid, UUID clientId) {
        return clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
    }

    private byte[] logo(TenantId tenantId, PayClient client) {
        if (client.getLogoEvidenceId() == null) return null;
        try { return evidenceFacade.download(tenantId, client.getLogoEvidenceId()).content(); }
        catch (Exception e) { log.warn("No logo for client={}: {}", client.getId(), e.getMessage()); return null; }
    }
}
