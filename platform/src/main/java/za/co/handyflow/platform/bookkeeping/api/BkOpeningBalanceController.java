package za.co.handyflow.platform.bookkeeping.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.bookkeeping.application.internal.BkOpeningBalanceService;
import za.co.handyflow.platform.bookkeeping.application.internal.BkOpeningBalanceService.Preview;
import za.co.handyflow.platform.bookkeeping.application.internal.BkOpeningBalanceService.Request;
import za.co.handyflow.platform.bookkeeping.dto.BkJournalEntryResponse;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/bookkeeping/clients/{clientId}/opening-balances")
@RequiredArgsConstructor
@Tag(name = "Bookkeeping - opening balances", description = "Take on a client from a trial balance as one balanced draft journal")
public class BkOpeningBalanceController {
    private final BkOpeningBalanceService service;
    private final FeatureGuard featureGuard;

    @PostMapping("/preview")
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Check a trial balance against the client's chart without saving anything")
    public ResponseEntity<ApiResponse<Preview>> preview(@PathVariable UUID clientId, @RequestBody Request body) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success(service.preview(TenantContext.getTenantIdAsObject(), clientId, body)));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('BOOKKEEPING_MANAGE','BOOKKEEPING_ADMIN')")
    @Operation(summary = "Create the opening balances as one draft journal. It still has to be posted like any journal.")
    public ResponseEntity<ApiResponse<BkJournalEntryResponse>> create(@PathVariable UUID clientId, @RequestBody Request body) {
        featureGuard.requireModule("bookkeeping");
        return ResponseEntity.ok(ApiResponse.success("Opening balances saved as a draft journal",
                service.create(TenantContext.getTenantIdAsObject(), clientId, TenantContext.getCurrentUserId(), body)));
    }
}
