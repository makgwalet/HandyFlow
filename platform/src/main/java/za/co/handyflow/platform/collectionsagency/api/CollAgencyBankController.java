package za.co.handyflow.platform.collectionsagency.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyBankService;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyBankService.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** Checks recorded receipts against the trust bank statement. Evidence only: nothing here changes a balance or posts to a ledger. */
@RestController
@RequestMapping("/api/v1/collections-agency/bank")
@RequiredArgsConstructor
@Tag(name = "Collections Agency - Bank statement check")
public class CollAgencyBankController {

    public record ImportBody(String fileName, List<NewLine> lines) {}
    public record MatchBody(UUID transactionId) {}
    public record IgnoreBody(String reason) {}

    private final CollAgencyBankService service;
    private final FeatureGuard featureGuard;

    @PostMapping("/imports")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Add trust bank statement lines. Lines already imported are skipped; a credit with the same amount and a reference found on the line is matched to its receipt automatically")
    public ResponseEntity<ApiResponse<ImportResult>> importLines(@RequestBody ImportBody body) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Imported",
                service.importLines(TenantContext.getTenantIdAsObject(), body.fileName(), body.lines(), TenantContext.getCurrentUserId())));
    }

    @GetMapping("/lines")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Statement lines, optionally only UNMATCHED, MATCHED or IGNORED. Unmatched credits carry a suggested receipt where there is one")
    public ResponseEntity<ApiResponse<List<LineView>>> lines(@RequestParam(required = false) String status) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.lines(TenantContext.getTenantIdAsObject(), status)));
    }

    @PostMapping("/lines/{lineId}/match")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Link a statement line to a recorded receipt. The amounts must be equal")
    public ResponseEntity<ApiResponse<Void>> match(@PathVariable UUID lineId, @RequestBody MatchBody body) {
        featureGuard.requireModule("collectionsagency");
        service.match(TenantContext.getTenantIdAsObject(), lineId, body.transactionId(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Matched", null));
    }

    @PostMapping("/lines/{lineId}/unmatch")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    public ResponseEntity<ApiResponse<Void>> unmatch(@PathVariable UUID lineId) {
        featureGuard.requireModule("collectionsagency");
        service.unmatch(TenantContext.getTenantIdAsObject(), lineId, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Undone", null));
    }

    @PostMapping("/lines/{lineId}/ignore")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Mark a line as not a debtor payment (for example a bank fee or a transfer between accounts). A reason is required")
    public ResponseEntity<ApiResponse<Void>> ignore(@PathVariable UUID lineId, @RequestBody IgnoreBody body) {
        featureGuard.requireModule("collectionsagency");
        service.ignore(TenantContext.getTenantIdAsObject(), lineId, body.reason(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Ignored", null));
    }

    @GetMapping("/unverified-receipts")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "Receipts recorded at least olderThanDays ago (default 3) with no bank statement line behind them")
    public ResponseEntity<ApiResponse<List<ReceiptView>>> unverified(@RequestParam(defaultValue = "3") int olderThanDays) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.unverifiedReceipts(TenantContext.getTenantIdAsObject(), olderThanDays)));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAnyAuthority('COLLECTIONSAGENCY_MANAGE','COLLECTIONSAGENCY_ADMIN')")
    @Operation(summary = "The trust balance held for all clients against the bank balance you give, with unmatched bank credits and receipts with no bank line")
    public ResponseEntity<ApiResponse<Summary>> summary(@RequestParam BigDecimal bankBalance) {
        featureGuard.requireModule("collectionsagency");
        return ResponseEntity.ok(ApiResponse.success(service.summary(TenantContext.getTenantIdAsObject(), bankBalance)));
    }
}
