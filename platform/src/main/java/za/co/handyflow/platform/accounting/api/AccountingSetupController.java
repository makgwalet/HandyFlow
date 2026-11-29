package za.co.handyflow.platform.accounting.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accounting.application.internal.AccountingSetupService;
import za.co.handyflow.platform.accounting.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/** Audit finding 1.5: the financial year, the opening balances, and each bank account's opening statement balance. */
@RestController
@RequestMapping("/api/v1/accounting/setup")
@RequiredArgsConstructor
@Tag(name = "Accounting set-up")
public class AccountingSetupController {

    private final AccountingSetupService service;

    @GetMapping
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Financial year, go-live date, whether opening balances are loaded, and bank opening balances")
    public ResponseEntity<ApiResponse<AccountingSetupResponse>> get() {
        return ResponseEntity.ok(ApiResponse.success("Success", service.get(TenantContext.getTenantIdAsObject())));
    }

    @PutMapping("/financial-year")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Set the month the financial year starts in")
    public ResponseEntity<ApiResponse<AccountingSetupResponse>> financialYear(@Valid @RequestBody FinancialYearRequest req) {
        service.setFinancialYear(TenantContext.getTenantIdAsObject(), req.startMonth(), TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Financial year saved", service.get(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/take-on")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Load opening balances as one balanced journal on the go-live date (once only)")
    public ResponseEntity<ApiResponse<JournalEntryResponse>> takeOn(@Valid @RequestBody TakeOnRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Opening balances loaded",
                service.takeOn(TenantContext.getTenantIdAsObject(), req, TenantContext.getCurrentUserId())));
    }

    @PutMapping("/bank-accounts/{id}/opening-balance")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Set what the bank statement showed when the books start (before any statement line is added)")
    public ResponseEntity<ApiResponse<AccountingSetupResponse>> bankOpening(
            @PathVariable UUID id, @Valid @RequestBody BankOpeningBalanceRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Opening balance saved",
                service.setBankOpening(TenantContext.getTenantIdAsObject(), id, req)));
    }
}
