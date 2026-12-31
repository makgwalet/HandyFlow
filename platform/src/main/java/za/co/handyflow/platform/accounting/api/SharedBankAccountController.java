package za.co.handyflow.platform.accounting.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accounting.application.internal.AccountingService;
import za.co.handyflow.platform.accounting.dto.BankAccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateBankAccountRequest;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;

/**
 * The tenant's bank accounts as a shared service (module seam step 3, audit F8).
 *
 * Invoicing, AP and Expenses need a "paid into / paid from" list whether or not the tenant has Accounting.
 * The old list lives under /api/v1/accounting/, which entitlement maps to the Accounting module, so it would be
 * refused once Accounting is enforced. This path is deliberately not in ModuleEntitlementPaths, so it is never
 * refused for a missing module.
 *
 * Listing and adding only touch the bank-account table: no chart of accounts is seeded and no journal is written.
 * Linking an account to the ledger, transactions and reconciliation stay in Accounting.
 */
@RestController
@RequestMapping("/api/v1/bank-accounts")
@RequiredArgsConstructor
@Tag(name = "Bank accounts", description = "Shared list of the tenant's bank accounts")
public class SharedBankAccountController {

    private final AccountingService accountingService;

    @GetMapping
    @PreAuthorize("hasAnyAuthority('ACCOUNTING_READ','AP_READ','AP_MANAGE','BILLING_READ','EXPENSES_ADMIN','INVOICE_PAYMENT','INVOICE_REFUND','PAYROLLBUREAU_MANAGE','PAYROLLBUREAU_ADMIN','SETTINGS_MANAGE')")
    @Operation(summary = "List active bank accounts (names and numbers only, no transactions)")
    public ResponseEntity<ApiResponse<List<BankAccountResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getBankAccounts(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping
    @PreAuthorize("hasAnyAuthority('ACCOUNTING_MANAGE','SETTINGS_MANAGE')")
    @Operation(summary = "Add a bank account (tenants without Accounting add theirs here)")
    public ResponseEntity<ApiResponse<BankAccountResponse>> create(@Valid @RequestBody CreateBankAccountRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Bank account added",
                accountingService.createBankAccount(TenantContext.getTenantIdAsObject(), req)));
    }
}
