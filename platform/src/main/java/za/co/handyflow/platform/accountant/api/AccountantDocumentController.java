package za.co.handyflow.platform.accountant.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accountant.application.internal.AccountantService;
import za.co.handyflow.platform.accountant.application.internal.documents.AccDocRules;
import za.co.handyflow.platform.accountant.application.internal.documents.AccountantDocumentService;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.UUID;

/**
 * The Accountant module's printed documents. Each returns an A4 PDF with a readable file name
 * ({@code FN-2026-0042 Client name.pdf}). The fee-note PDF itself stays at {@code GET /fee-notes/{id}/pdf} in
 * {@link AccountantController} and now prints through the same engine.
 */
@RestController
@RequestMapping("/api/v1/accountant")
@RequiredArgsConstructor
@Tag(name = "Accountant — documents", description = "Printed documents: tax invoices, credit notes, statements, receipts, engagement letters, trial balances")
public class AccountantDocumentController {

    private final AccountantDocumentService documents;
    private final AccountantService accountantService;

    @GetMapping(value = "/tax-documents/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_FINANCE_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "A recorded tax invoice or credit note as a PDF, exactly as issued")
    public ResponseEntity<byte[]> taxDocument(@PathVariable UUID id) {
        return pdf(documents.taxDocument(tenant(), id));
    }

    @GetMapping(value = "/clients/{clientId}/statement/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_FINANCE_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Statement of account for a client with ageing and a remittance advice; defaults to the last three months")
    public ResponseEntity<byte[]> statement(@PathVariable UUID clientId,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return pdf(documents.statement(tenant(), clientId, from, to));
    }

    @GetMapping(value = "/client-groups/{id}/statement/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_FINANCE_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Group statement as a PDF: every unpaid fee note of the group's clients the caller may see, with ageing")
    public ResponseEntity<byte[]> groupStatement(@PathVariable UUID id) {
        return pdf(documents.groupStatement(tenant(), id));
    }

    @GetMapping(value = "/payments/{id}/receipt/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_FINANCE_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Receipt for a payment recorded against a fee note")
    public ResponseEntity<byte[]> receipt(@PathVariable UUID id) {
        return pdf(documents.receipt(tenant(), id));
    }

    @GetMapping(value = "/letters/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_CLIENT_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Engagement letter as a PDF with signature blocks; a sent letter prints its frozen wording")
    public ResponseEntity<byte[]> letter(@PathVariable UUID id) {
        return pdf(documents.engagementLetter(tenant(), id));
    }

    @GetMapping(value = "/clients/{clientId}/trial-balance/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize("hasAnyAuthority('ACCOUNTANT_FINANCE_READ', 'ACCOUNTANT_READ')")
    @Operation(summary = "Trial balance for a client month as a PDF, grouped by account type, with the year's review status")
    public ResponseEntity<byte[]> trialBalance(@PathVariable UUID clientId, @RequestParam int periodYear, @RequestParam int periodMonth,
                                               @RequestParam(defaultValue = "true") boolean hideZeroLines) {
        TenantId t = tenant();
        var tb = accountantService.getTrialBalance(t, clientId, periodYear, periodMonth);
        return pdf(documents.trialBalance(t, clientId, tb, hideZeroLines));
    }

    static ResponseEntity<byte[]> pdf(AccountantDocumentService.Pdf pdf) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, AccDocRules.contentDisposition(pdf.fileName()))
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdf.bytes());
    }

    private static TenantId tenant() { return TenantContext.getTenantIdAsObject(); }
}
