package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import za.co.handyflow.platform.invoicing.application.internal.AccountingExportRules;
import za.co.handyflow.platform.invoicing.application.internal.AccountingExportService;
import za.co.handyflow.platform.shared.TenantContext;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/** Issued invoices as a CSV for Xero, Sage or a plain file. Read only; an API key with invoicing access can call it. */
@RestController
@RequestMapping("/api/v1/invoicing/export")
@RequiredArgsConstructor
public class AccountingExportController {

    private final AccountingExportService service;

    @GetMapping("/accounting")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Issued invoices between two dates as CSV (format = xero, sage or generic)")
    public ResponseEntity<byte[]> accounting(@RequestParam String format,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                             @RequestParam(required = false) String salesAccount,
                                             @RequestParam(required = false) String taxStandard,
                                             @RequestParam(required = false) String taxZero) {
        String csv = service.export(TenantContext.getTenantIdAsObject(), TenantContext.getCurrentUserId(), format, from, to,
                new AccountingExportRules.Options(salesAccount, taxStandard, taxZero));
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(AccountingExportRules.fileName(format, from, to)).build().toString())
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
