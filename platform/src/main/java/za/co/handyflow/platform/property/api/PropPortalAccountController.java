package za.co.handyflow.platform.property.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.property.application.internal.PropPortalAccountService;
import za.co.handyflow.platform.property.application.internal.PropertyDocumentService;
import za.co.handyflow.platform.property.dto.DepositDtos.DepositStatement;
import za.co.handyflow.platform.property.dto.LedgerDtos.LedgerResponse;
import za.co.handyflow.platform.property.dto.PortalAccountDtos.*;
import za.co.handyflow.platform.shared.ApiResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The tenant's rent account in the portal (PR-7). Every call is checked against the caller's own lease grant. */
@RestController
@RequestMapping("/api/v1/property/portal/leases/{leaseId}")
@RequiredArgsConstructor
@PreAuthorize("hasAuthority('PORTAL_USER')")
@Tag(name = "Property Tenant Portal account", description = "Statement, documents, notices, maintenance, contact details")
public class PropPortalAccountController {

    private final PropPortalAccountService service;

    private UUID user() { return UUID.fromString(SecurityContextHolder.getContext().getAuthentication().getPrincipal().toString()); }

    @GetMapping("/landlord")
    public ResponseEntity<ApiResponse<LandlordInfo>> landlord(@PathVariable UUID leaseId) { return ResponseEntity.ok(ApiResponse.success(service.landlord(user(), leaseId))); }

    @GetMapping("/account")
    @Operation(summary = "Balance and every charge, payment and credit on this lease")
    public ResponseEntity<ApiResponse<LedgerResponse>> account(@PathVariable UUID leaseId) { return ResponseEntity.ok(ApiResponse.success(service.account(user(), leaseId))); }

    @GetMapping("/deposit")
    public ResponseEntity<ApiResponse<DepositStatement>> deposit(@PathVariable UUID leaseId) { return ResponseEntity.ok(ApiResponse.success(service.deposit(user(), leaseId))); }

    @GetMapping(value = "/statement/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> statement(@PathVariable UUID leaseId,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return pdf(service.statementPdf(user(), leaseId, from, to), "Statement");
    }

    @GetMapping(value = "/receipts/{receiptId}/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> receipt(@PathVariable UUID leaseId, @PathVariable UUID receiptId) { return pdf(service.receiptPdf(user(), leaseId, receiptId), "Receipt"); }

    @GetMapping(value = "/charges/{chargeId}/invoice/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> invoice(@PathVariable UUID leaseId, @PathVariable UUID chargeId) { return pdf(service.invoicePdf(user(), leaseId, chargeId), "Invoice"); }

    @GetMapping(value = "/deposit/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> depositPdf(@PathVariable UUID leaseId) { return pdf(service.depositPdf(user(), leaseId), "Deposit statement"); }

    @GetMapping("/notices")
    public ResponseEntity<ApiResponse<List<PortalNotice>>> notices(@PathVariable UUID leaseId) { return ResponseEntity.ok(ApiResponse.success(service.notices(user(), leaseId))); }

    @GetMapping(value = "/notices/{noticeId}/pdf", produces = "application/pdf")
    public ResponseEntity<byte[]> noticePdf(@PathVariable UUID leaseId, @PathVariable UUID noticeId) { return pdf(service.noticePdf(user(), leaseId, noticeId), "Notice"); }

    @PostMapping("/notices/{noticeId}/acknowledge")
    @Operation(summary = "Confirm you have read a notice")
    public ResponseEntity<ApiResponse<Void>> acknowledge(@PathVariable UUID leaseId, @PathVariable UUID noticeId) {
        service.acknowledge(user(), leaseId, noticeId);
        return ResponseEntity.ok(ApiResponse.success("Thank you", null));
    }

    @PutMapping("/profile")
    @Operation(summary = "Update your phone number or email address")
    public ResponseEntity<ApiResponse<Void>> profile(@PathVariable UUID leaseId, @Valid @RequestBody ProfileRequest r) {
        service.updateProfile(user(), leaseId, r);
        return ResponseEntity.ok(ApiResponse.success("Saved", null));
    }

    @GetMapping("/maintenance")
    public ResponseEntity<ApiResponse<List<MaintenanceRow>>> requests(@PathVariable UUID leaseId) { return ResponseEntity.ok(ApiResponse.success(service.myRequests(user(), leaseId))); }

    @PostMapping("/maintenance")
    public ResponseEntity<ApiResponse<MaintenanceRow>> create(@PathVariable UUID leaseId, @Valid @RequestBody MaintenanceCreate r) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Request sent", service.createRequest(user(), leaseId, r)));
    }

    @DeleteMapping("/maintenance/{requestId}")
    public ResponseEntity<ApiResponse<Void>> cancel(@PathVariable UUID leaseId, @PathVariable UUID requestId) {
        service.cancelRequest(user(), leaseId, requestId);
        return ResponseEntity.ok(ApiResponse.success("Cancelled", null));
    }

    private static ResponseEntity<byte[]> pdf(byte[] bytes, String name) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"" + PropertyDocumentService.fileName(name, "") + "\"")
                .header("Content-Type", "application/pdf").header("Cache-Control", "no-store").body(bytes);
    }
}
