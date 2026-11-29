package za.co.handyflow.platform.invoicing.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.invoicing.application.internal.WriteOffService;
import za.co.handyflow.platform.invoicing.dto.WriteOffDtos;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/**
 * Bad-debt write-offs. Asking uses the credit-note issuing permission and deciding uses the credit-note approval permission (the same
 * two-person rule), and the person who asked can never approve. Recording money recovered uses the payment permission.
 */
@RestController
@RequestMapping("/api/v1/invoicing/write-offs")
@RequiredArgsConstructor
@Tag(name = "Bad-debt write-offs")
public class WriteOffController {

    private final WriteOffService service;

    @GetMapping
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "Write-offs, newest first; ?status=REQUESTED|APPROVED|REJECTED|REVERSED")
    public ResponseEntity<ApiResponse<List<WriteOffDtos.Response>>> list(@RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success("Write-offs", service.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/invoice/{invoiceId}")
    @PreAuthorize("hasAuthority('INVOICE_READ')")
    @Operation(summary = "The write-offs of one invoice")
    public ResponseEntity<ApiResponse<List<WriteOffDtos.Response>>> forInvoice(@PathVariable UUID invoiceId) {
        return ResponseEntity.ok(ApiResponse.success("Write-offs", service.forInvoice(TenantContext.getTenantIdAsObject(), invoiceId)));
    }

    @PostMapping("/invoice/{invoiceId}")
    @PreAuthorize("hasAuthority('CREDIT_NOTE_ISSUE')")
    @Operation(summary = "Ask for (part of) an invoice to be written off as a bad debt. A different person approves it")
    public ResponseEntity<ApiResponse<WriteOffDtos.Response>> request(@PathVariable UUID invoiceId, @RequestBody WriteOffDtos.RequestBody body) {
        return ResponseEntity.status(201).body(ApiResponse.success("Write-off requested",
                service.request(TenantContext.getTenantIdAsObject(), invoiceId, body, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/approve")
    @PreAuthorize("hasAuthority('CREDIT_NOTE_APPROVE')")
    @Operation(summary = "Approve a write-off (not the person who asked). The invoice's balance drops and the ledger is posted")
    public ResponseEntity<ApiResponse<WriteOffDtos.Response>> approve(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Write-off approved",
                service.approve(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize("hasAuthority('CREDIT_NOTE_APPROVE')")
    @Operation(summary = "Reject a write-off request, with a reason")
    public ResponseEntity<ApiResponse<WriteOffDtos.Response>> reject(@PathVariable UUID id, @RequestBody WriteOffDtos.DecisionBody body) {
        return ResponseEntity.ok(ApiResponse.success("Write-off rejected",
                service.reject(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), body == null ? null : body.note())));
    }

    @PostMapping("/{id}/reverse")
    @PreAuthorize("hasAuthority('CREDIT_NOTE_APPROVE')")
    @Operation(summary = "Undo an approved write-off made in error. Only while its VAT period is open and nothing has been recovered")
    public ResponseEntity<ApiResponse<WriteOffDtos.Response>> reverse(@PathVariable UUID id, @RequestBody WriteOffDtos.DecisionBody body) {
        return ResponseEntity.ok(ApiResponse.success("Write-off reversed",
                service.reverse(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), body == null ? null : body.note())));
    }

    @PostMapping("/invoice/{invoiceId}/recoveries")
    @PreAuthorize("hasAuthority('INVOICE_PAYMENT')")
    @Operation(summary = "Record money received on a written-off invoice: income, with the VAT of it re-declared")
    public ResponseEntity<ApiResponse<List<WriteOffDtos.Response>>> recover(@PathVariable UUID invoiceId, @RequestBody WriteOffDtos.RecoveryBody body) {
        return ResponseEntity.ok(ApiResponse.success("Recovery recorded",
                service.recover(TenantContext.getTenantIdAsObject(), invoiceId, body, TenantContext.getCurrentUserId())));
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAnyAuthority('SETTINGS_MANAGE', 'INVOICE_READ')")
    @Operation(summary = "Whether the company is on the payments basis, and the time limit for the VAT claim")
    public ResponseEntity<ApiResponse<WriteOffDtos.Settings>> settings() {
        return ResponseEntity.ok(ApiResponse.success("Write-off settings", service.settings(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('SETTINGS_MANAGE')")
    @Operation(summary = "Set the VAT basis and the claim time limit (5 years until confirmed with a tax adviser)")
    public ResponseEntity<ApiResponse<WriteOffDtos.Settings>> setSettings(@RequestBody WriteOffDtos.SettingsBody body) {
        return ResponseEntity.ok(ApiResponse.success("Write-off settings saved",
                service.setSettings(TenantContext.getTenantIdAsObject(), body, TenantContext.getCurrentUserId())));
    }
}
