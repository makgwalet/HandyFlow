package za.co.handyflow.platform.payrollbureau.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.payrollbureau.application.internal.PayDesignService;
import za.co.handyflow.platform.payrollbureau.application.internal.PayDocumentService;
import za.co.handyflow.platform.payrollbureau.dto.PayDesignDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** A client's payslip and tax certificate design, with previews. */
@RestController
@RequestMapping("/api/v1/payroll-bureau/clients/{clientId}")
@RequiredArgsConstructor
@Tag(name = "Payroll Bureau Designs", description = "Payslip and tax certificate design per client")
public class PayDesignController {

    private static final String READ_ANY = "hasAnyAuthority('PAYROLLBUREAU_READ','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";
    private static final String MANAGE_ANY = "hasAnyAuthority('PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN')";

    private final PayDesignService designService;
    private final PayDocumentService documentService;
    private final FeatureGuard featureGuard;

    @GetMapping("/design")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "The client's saved design, or the defaults")
    public ResponseEntity<ApiResponse<DesignResponse>> get(@PathVariable UUID clientId) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(designService.get(TenantContext.getTenantIdAsObject(), clientId)));
    }

    @PutMapping("/design")
    @PreAuthorize(MANAGE_ANY)
    @Operation(summary = "Save the design; it applies to every payslip and certificate copy made from then on")
    public ResponseEntity<ApiResponse<DesignResponse>> save(@PathVariable UUID clientId, @Valid @RequestBody DesignRequest req) {
        featureGuard.requireModule("payrollbureau");
        return ResponseEntity.ok(ApiResponse.success(designService.save(TenantContext.getTenantIdAsObject(), clientId, TenantContext.getCurrentUserId(), req)));
    }

    @PostMapping("/design/preview")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "A sample PDF in the design on screen, saved or not; document is PAYSLIP or CERTIFICATE")
    public ResponseEntity<byte[]> preview(@PathVariable UUID clientId, @RequestParam String document, @Valid @RequestBody DesignRequest req) {
        featureGuard.requireModule("payrollbureau");
        byte[] pdf;
        if ("PAYSLIP".equalsIgnoreCase(document)) pdf = documentService.previewPayslip(TenantContext.getTenantIdAsObject(), clientId, req);
        else if ("CERTIFICATE".equalsIgnoreCase(document)) pdf = documentService.previewCertificate(TenantContext.getTenantIdAsObject(), clientId, req);
        else throw new HandyFlowException("Choose PAYSLIP or CERTIFICATE.", HttpStatus.BAD_REQUEST, "INVALID_DOCUMENT");
        return pdf(pdf, "design-preview.pdf");
    }

    @GetMapping("/emp501/certificates/{employeeId}/pdf")
    @PreAuthorize(READ_ANY)
    @Operation(summary = "The employee's copy of a tax certificate in the client's design; refused while the certificate has a blocking problem")
    public ResponseEntity<byte[]> certificateCopy(@PathVariable UUID clientId, @PathVariable UUID employeeId, @RequestParam String period, @RequestParam int taxYear) {
        featureGuard.requireModule("payrollbureau");
        return pdf(documentService.taxCertificateCopy(TenantContext.getTenantIdAsObject(), clientId, employeeId, period.toUpperCase(), taxYear), "tax-certificate-copy.pdf");
    }

    private ResponseEntity<byte[]> pdf(byte[] body, String name) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "inline; filename=\"" + name + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.APPLICATION_PDF)
                .body(body);
    }
}
