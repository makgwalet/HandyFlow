package za.co.handyflow.platform.accounting.api;

import za.co.handyflow.platform.accounting.application.internal.AccountingClock;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.handyflow.platform.accounting.application.internal.AccountingReportPdfService;
import za.co.handyflow.platform.accounting.application.internal.AccountingService;
import za.co.handyflow.platform.accounting.application.internal.LedgerPostingService;
import za.co.handyflow.platform.accounting.application.internal.PeriodLockService;
import za.co.handyflow.platform.accounting.domain.rules.Vat201Rules;
import za.co.handyflow.platform.accounting.dto.*;
import za.co.handyflow.platform.shared.ApiResponse;
import za.co.handyflow.platform.shared.TenantContext;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * FIX: backlog 8.1 — every mutating endpoint in this controller was
 * gated on hasAuthority('USER_READ') instead of a real write authority.
 * Originally found on three endpoints; a full audit of every method in
 * this file (confirmed complete, start to finish) found the scope was
 * genuinely controller-wide — 14 mutating endpoints in total, not three.
 * This looks like USER_READ was used as a placeholder authority across
 * the whole controller and never corrected per-endpoint, exactly as the
 * backlog's own finding suspected.
 * <p>
 * Two authorities now used, following the same segregation-of-duties
 * precedent already established elsewhere in this codebase (SCM's
 * SCM_ORDER for create/submit vs. the stricter SCM_ADMIN for approval;
 * Projects' PM_WRITE vs. PM_APPROVE) rather than one flat write
 * permission for every mutation:
 *   ACCOUNTING_MANAGE — routine creates/edits (accounts, draft journal
 *     entries, bank accounts, transactions, VAT period open/attach).
 *   ACCOUNTING_ADMIN  — the three genuinely hard-to-undo actions:
 *     posting a journal entry (locks it, makes it real), reversing a
 *     posted entry (the backlog's own finding calls this "arguably more
 *     consequential than posting"), and closing a VAT period (a
 *     compliance-significant, effectively one-way action).
 * Both permissions already exist — auto-generated per module by
 * AdminLookupService.createModule(), same as every other module's
 * READ/MANAGE/ADMIN triplet — so this is a pure @PreAuthorize
 * correction, no new permission or migration needed.
 * <p>
 * Reads (finance patch F1, 2026-10-13): every read used to need only
 * USER_READ, so any signed-in user could read the whole ledger. They now
 * need ACCOUNTING_READ (granted by V383 to roles that already manage or
 * administer accounting, and to OWNER roles). The bank-account list is
 * also open to AP, which pays from those accounts.
 */
@RestController
@RequestMapping("/api/v1/accounting")
@RequiredArgsConstructor
@Tag(name = "Accounting", description = "Chart of accounts, journals, bank accounts, VAT, reports")
public class AccountingController {

    private final AccountingClock acctClock;
    private final AccountingService accountingService;
    private final AccountingReportPdfService reportPdfService;
    private final LedgerPostingService ledgerPosting;
    private final PeriodLockService periodLock;
    private final za.co.handyflow.platform.accounting.application.internal.JournalAttachmentService journalAttachments;
    private final za.co.handyflow.platform.accounting.application.internal.InvoiceLedgerRepairService invoiceRepair;
    private final za.co.handyflow.platform.accounting.application.internal.VatReturnService vatReturns;
    private final za.co.handyflow.platform.accounting.application.internal.AccountAdminService accountAdmin;
    private final za.co.handyflow.platform.accounting.application.internal.GeneralLedgerService generalLedger;
    private final za.co.handyflow.platform.accounting.application.internal.DashboardService dashboard;
    private final za.co.handyflow.platform.accounting.application.internal.BankAccountAdminService bankAdmin;
    private final za.co.handyflow.platform.accounting.application.internal.SubLedgerService subLedger;

    // ── Chart of Accounts ─────────────────────────────────────────────────────

    @GetMapping("/accounts")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Get chart of accounts (seeds standard SA accounts on first call)")
    public ResponseEntity<ApiResponse<List<AccountResponse>>> getAccounts() {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getAccounts(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/accounts/type/{type}")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Get accounts by type: ASSET | LIABILITY | EQUITY | INCOME | EXPENSE")
    public ResponseEntity<ApiResponse<List<AccountResponse>>> getAccountsByType(
            @PathVariable String type) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getAccountsByType(TenantContext.getTenantIdAsObject(), type)));
    }

    @GetMapping("/accounts/balances")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Every account, switched-off ones too, with debits, credits and balance as at a date (today when not given)")
    public ResponseEntity<ApiResponse<List<AccountBalanceResponse>>> getAccountBalances(
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate asAt) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountAdmin.balances(TenantContext.getTenantIdAsObject(), asAt)));
    }

    @PutMapping("/accounts/{id}")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Edit an account. A standard account keeps its code and type; an account with journals or an opening balance keeps its type")
    public ResponseEntity<ApiResponse<AccountResponse>> updateAccount(@PathVariable UUID id, @Valid @RequestBody UpdateAccountRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Account updated",
                accountAdmin.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/accounts/{id}/deactivate")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Switch an account off. Refused for a standard account, one with a balance, draft journal lines, or a bank account on it")
    public ResponseEntity<ApiResponse<AccountResponse>> deactivateAccount(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Account switched off",
                accountAdmin.deactivate(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/accounts/{id}/activate")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Switch a switched-off account back on")
    public ResponseEntity<ApiResponse<AccountResponse>> activateAccount(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Account switched on",
                accountAdmin.activate(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/accounts")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Create a custom account — the 47 seeded accounts cover most cases, this is for the one or two a real business always ends up needing")
    public ResponseEntity<ApiResponse<AccountResponse>> createAccount(
            @Valid @RequestBody CreateAccountRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Account created",
                accountingService.createAccount(TenantContext.getTenantIdAsObject(), req)));
    }

    // ── Journal Entries ───────────────────────────────────────────────────────

    @GetMapping("/journal-entries")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "List journal entries, newest first, paged (size up to 200). Filters: status (DRAFT | POSTED | REVERSED), from/to entry date, q (text in number, description or reference), accountId (journals that touch it)")
    public ResponseEntity<ApiResponse<Page<JournalEntryResponse>>> getJournalEntries(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID accountId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.searchJournalEntries(TenantContext.getTenantIdAsObject(), status, from, to, q, accountId, page, size)));
    }

    @PostMapping("/journal-entries")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Create a double-entry journal entry (must balance: total debits = total credits)")
    public ResponseEntity<ApiResponse<JournalEntryResponse>> createJournalEntry(
            @Valid @RequestBody CreateJournalEntryRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Journal entry created",
                accountingService.createJournalEntry(TenantContext.getTenantIdAsObject(), req,
                        TenantContext.getCurrentUserId())));
    }

    @PutMapping("/journal-entries/{id}")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Edit a DRAFT journal entry a person made (date, description, reference, type and lines). The editor becomes its maker, so a different person must post it. System drafts and drafted reversals cannot be edited.")
    public ResponseEntity<ApiResponse<JournalEntryResponse>> updateJournalEntry(
            @PathVariable UUID id, @Valid @RequestBody CreateJournalEntryRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Journal entry updated",
                accountingService.updateDraft(TenantContext.getTenantIdAsObject(), id, req, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/journal-entries/{id}/post")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Post a DRAFT journal entry (locks it — cannot be edited after posting). Requires a different person from whoever created it, if a creator was recorded.")
    public ResponseEntity<ApiResponse<JournalEntryResponse>> postJournalEntry(
            @PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Journal entry posted",
                accountingService.postJournalEntryWithReview(TenantContext.getTenantIdAsObject(), id,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/journal-entries/{id}/reverse")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Draft the reversal of a POSTED journal entry (equal and opposite, dated today or the supplied date). A different person posts the draft; the original is marked REVERSED then.")
    public ResponseEntity<ApiResponse<JournalEntryResponse>> reverseJournalEntry(
            @PathVariable UUID id,
            @RequestBody(required = false) ReverseJournalRequest req) {
        LocalDate reversalDate = req != null ? req.reversalDate() : null;
        return ResponseEntity.ok(ApiResponse.success("Reversal drafted. A different person must post it",
                accountingService.reverseJournalEntry(TenantContext.getTenantIdAsObject(), id, reversalDate,
                        TenantContext.getCurrentUserId())));
    }

    @DeleteMapping("/journal-entries/{id}")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Discard a DRAFT journal entry (for example a reversal that will not be posted). Posted entries cannot be discarded; reverse them.")
    public ResponseEntity<ApiResponse<Void>> discardJournalEntry(@PathVariable UUID id) {
        accountingService.discardDraft(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success("Draft journal discarded", null));
    }

    @GetMapping("/journal-entries/{id}/attachments")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "The supporting documents attached to a journal entry")
    public ResponseEntity<ApiResponse<List<JournalAttachmentResponse>>> listJournalAttachments(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Success", journalAttachments.list(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping(value = "/journal-entries/{id}/attachments", consumes = "multipart/form-data")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Attach a supporting document (PDF, PNG, JPEG, CSV or .xlsx, up to 5 MB, at most 10 per journal). Allowed on posted journals too.")
    public ResponseEntity<ApiResponse<JournalAttachmentResponse>> addJournalAttachment(
            @PathVariable UUID id, @RequestParam("file") org.springframework.web.multipart.MultipartFile file) {
        return ResponseEntity.ok(ApiResponse.success("Attachment added",
                journalAttachments.add(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId(), file)));
    }

    @GetMapping("/journal-entries/{id}/attachments/{attachmentId}/download")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Download an attached document")
    public ResponseEntity<byte[]> downloadJournalAttachment(@PathVariable UUID id, @PathVariable UUID attachmentId) {
        var d = journalAttachments.download(TenantContext.getTenantIdAsObject(), id, attachmentId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + d.fileName() + "\"")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(MediaType.parseMediaType(d.contentType()))
                .body(d.content());
    }

    @DeleteMapping("/journal-entries/{id}/attachments/{attachmentId}")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Remove an attachment from a DRAFT journal. Attachments on a posted journal stay.")
    public ResponseEntity<ApiResponse<Void>> removeJournalAttachment(@PathVariable UUID id, @PathVariable UUID attachmentId) {
        journalAttachments.remove(TenantContext.getTenantIdAsObject(), id, attachmentId);
        return ResponseEntity.ok(ApiResponse.success("Attachment removed", null));
    }

    // ── Period lock (finance patch F5) ────────────────────────────────────────

    @GetMapping("/period-lock")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "The lock date (no journal on or before it can be created or posted) and its history")
    public ResponseEntity<ApiResponse<PeriodLockResponse>> getPeriodLock() {
        return ResponseEntity.ok(ApiResponse.success("Success", periodLock.get(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/period-lock")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Close the books up to and including a date (moves the lock date forward only)")
    public ResponseEntity<ApiResponse<PeriodLockResponse>> lockPeriod(@RequestBody LockPeriodRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Books closed",
                periodLock.lock(TenantContext.getTenantIdAsObject(), req != null ? req.lockedThrough() : null,
                        req != null ? req.note() : null, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/period-lock/reopen")
    @PreAuthorize("hasAuthority('ACCOUNTING_PERIOD_REOPEN')")
    @Operation(summary = "Reopen closed periods: move the lock date back (or clear it), with the reason")
    public ResponseEntity<ApiResponse<PeriodLockResponse>> reopenPeriod(@RequestBody ReopenPeriodRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Period reopened",
                periodLock.reopen(TenantContext.getTenantIdAsObject(), req != null ? req.lockedThrough() : null,
                        req != null ? req.reason() : null, TenantContext.getCurrentUserId())));
    }

    public record LockPeriodRequest(LocalDate lockedThrough, String note) {}
    public record ReopenPeriodRequest(LocalDate lockedThrough, String reason) {}

    // ── Posting problems (finance patch F4) ───────────────────────────────────

    @GetMapping("/posting-failures")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Postings that failed: OPEN (default), RESOLVED, DISMISSED or ALL")
    public ResponseEntity<ApiResponse<List<PostingFailureResponse>>> getPostingFailures(
            @RequestParam(required = false) String status) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                ledgerPosting.list(TenantContext.getTenantIdAsObject(), status)));
    }

    @GetMapping("/posting-failures/count")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "How many postings are waiting to be fixed")
    public ResponseEntity<ApiResponse<Long>> countPostingFailures() {
        return ResponseEntity.ok(ApiResponse.success("Success",
                ledgerPosting.openCount(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/invoice-ledger-repair")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Issued invoices that have no issuance journal (INV-01), how many fall into each date category, and where each would be posted. Changes nothing")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.accounting.application.internal.InvoiceLedgerRepairService.Preview>> invoiceRepairPreview() {
        return ResponseEntity.ok(ApiResponse.success(invoiceRepair.preview(TenantContext.getTenantIdAsObject())));
    }

    public record RepairApprovalRequest(String reason) {}

    @PostMapping("/invoice-ledger-repair/approve")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Sign off the previewed list of invoices for the INV-01 repair, with a reason. Valid for 24 hours and only for that exact list")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.accounting.application.internal.InvoiceLedgerRepairService.Approval>> approveInvoiceRepair(
            @RequestBody RepairApprovalRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Approved", invoiceRepair.approve(TenantContext.getTenantIdAsObject(),
                req == null ? null : req.reason(), TenantContext.getCurrentUserId())));
    }

    @PostMapping("/invoice-ledger-repair/{approvalId}/run")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Post the approved INV-01 repair. Locked periods are never bypassed; the person who approved cannot also run it where another administrator exists")
    public ResponseEntity<ApiResponse<za.co.handyflow.platform.accounting.application.internal.InvoiceLedgerRepairService.Result>> runInvoiceRepair(
            @PathVariable UUID approvalId) {
        return ResponseEntity.ok(ApiResponse.success("Done", invoiceRepair.repair(TenantContext.getTenantIdAsObject(), approvalId,
                TenantContext.getCurrentUserId())));
    }

    @PostMapping("/posting-failures/{id}/retry")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Post the failed journal again")
    public ResponseEntity<ApiResponse<PostingFailureResponse>> retryPostingFailure(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Posted",
                ledgerPosting.retry(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/posting-failures/{id}/dismiss")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Close a failed posting that should not be posted, with the reason")
    public ResponseEntity<ApiResponse<PostingFailureResponse>> dismissPostingFailure(
            @PathVariable UUID id, @RequestBody DismissPostingFailureRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Dismissed",
                ledgerPosting.dismiss(TenantContext.getTenantIdAsObject(), id, req != null ? req.note() : null,
                        TenantContext.getCurrentUserId())));
    }

    public record DismissPostingFailureRequest(String note) {}

    // ── Bank Accounts ─────────────────────────────────────────────────────────

    @GetMapping("/bank-accounts")
    // AP pays from these accounts, so its payment screens may list them (names and balances only, no transactions).
    @PreAuthorize("hasAnyAuthority('ACCOUNTING_READ','AP_READ','AP_MANAGE','BILLING_READ','EXPENSES_ADMIN','INVOICE_PAYMENT','INVOICE_REFUND')")
    @Operation(summary = "List bank accounts")
    public ResponseEntity<ApiResponse<List<BankAccountResponse>>> getBankAccounts(
            @RequestParam(defaultValue = "false") boolean includeClosed) {
        return ResponseEntity.ok(ApiResponse.success("Success", includeClosed
                ? bankAdmin.listIncludingClosed(TenantContext.getTenantIdAsObject())
                : accountingService.getBankAccounts(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/bank-accounts")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Register a new bank account")
    public ResponseEntity<ApiResponse<BankAccountResponse>> createBankAccount(
            @Valid @RequestBody CreateBankAccountRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Bank account added",
                accountingService.createBankAccount(TenantContext.getTenantIdAsObject(), req)));
    }

    @PutMapping("/bank-accounts/{id}")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Correct a bank account's name, number, branch code or type")
    public ResponseEntity<ApiResponse<BankAccountResponse>> updateBankAccount(
            @PathVariable UUID id, @Valid @RequestBody UpdateBankAccountRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Bank account updated", bankAdmin.update(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/bank-accounts/{id}/close")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Close a bank account: refused while statement lines are unreconciled or the statement balance is not zero")
    public ResponseEntity<ApiResponse<BankAccountResponse>> closeBankAccount(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Bank account closed", bankAdmin.close(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/bank-accounts/{id}/reopen")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Reopen a closed bank account")
    public ResponseEntity<ApiResponse<BankAccountResponse>> reopenBankAccount(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Bank account reopened", bankAdmin.reopen(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/bank-accounts/{id}/link-account")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Link (or relink) a bank account to its Chart of Accounts entry — required before reconciliation's match-candidates search can work, since bank accounts aren't linked automatically at creation")
    public ResponseEntity<ApiResponse<BankAccountResponse>> linkBankAccount(
            @PathVariable UUID id,
            @Valid @RequestBody LinkBankAccountRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Bank account linked",
                accountingService.linkBankAccount(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PutMapping("/bank-accounts/{id}/low-balance-threshold")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Set or clear (pass null) this account's low-balance alert threshold. No threshold set means no alerting for that account.")
    public ResponseEntity<ApiResponse<BankAccountResponse>> setLowBalanceThreshold(
            @PathVariable UUID id,
            @RequestBody SetLowBalanceThresholdRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Threshold updated",
                accountingService.updateLowBalanceThreshold(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/bank-accounts/{id}/transactions")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "List a bank account's statement lines, newest first, paged (size up to 200). Filters: from/to date, q (description, reference or amount), reconciled (ALL | RECONCILED | UNRECONCILED)")
    public ResponseEntity<ApiResponse<Page<BankTransactionResponse>>> getBankTransactions(
            @PathVariable UUID id,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String reconciled,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.searchBankTransactions(TenantContext.getTenantIdAsObject(), id, from, to, q, reconciled, page, size)));
    }

    @PostMapping("/bank-accounts/{id}/transactions")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Add a bank transaction (CREDIT = money in, DEBIT = money out)")
    public ResponseEntity<ApiResponse<BankAccountResponse>> addTransaction(
            @PathVariable UUID id,
            @Valid @RequestBody AddBankTransactionRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("Transaction recorded",
                accountingService.addTransaction(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @PostMapping("/bank-accounts/{id}/transactions/import")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Bulk import bank transactions from a generic 4-column CSV (Date, Description, Reference, Amount — signed, header row expected). Duplicates are skipped, not errored.")
    public ResponseEntity<ApiResponse<ImportBankTransactionsResponse>> importBankTransactions(
            @PathVariable UUID id,
            @Valid @RequestBody ImportBankTransactionsRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Import complete",
                accountingService.importBankTransactions(TenantContext.getTenantIdAsObject(), id, req)));
    }

    @GetMapping("/bank-accounts/{id}/transactions/{txId}/match-candidates")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Suggested journal line matches for reconciling this bank transaction, best match first")
    public ResponseEntity<ApiResponse<List<MatchCandidateResponse>>> getMatchCandidates(
            @PathVariable UUID id, @PathVariable UUID txId) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getMatchCandidates(TenantContext.getTenantIdAsObject(), id, txId)));
    }

    @PostMapping("/bank-accounts/{id}/transactions/{txId}/reconcile")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Reconcile a bank transaction against an existing journal line")
    public ResponseEntity<ApiResponse<BankTransactionResponse>> reconcileTransaction(
            @PathVariable UUID id, @PathVariable UUID txId,
            @Valid @RequestBody ReconcileRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Transaction reconciled",
                accountingService.reconcileTransaction(TenantContext.getTenantIdAsObject(), id, txId, req,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/bank-accounts/{id}/transactions/{txId}/unreconcile")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Undo a match to an existing journal line (not allowed once the period is signed off)")
    public ResponseEntity<ApiResponse<BankTransactionResponse>> unreconcileTransaction(
            @PathVariable UUID id, @PathVariable UUID txId) {
        return ResponseEntity.ok(ApiResponse.success("Match removed",
                accountingService.unreconcileTransaction(TenantContext.getTenantIdAsObject(), id, txId,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/bank-accounts/{id}/transactions/{txId}/undo-booking")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Undo a line that was booked by creating a journal: drafts the journal's reversal (a second person posts it), then, once it is reversed, frees the line")
    public ResponseEntity<ApiResponse<UndoBookingResponse>> undoBooking(@PathVariable UUID id, @PathVariable UUID txId) {
        UndoBookingResponse r = accountingService.undoBooking(TenantContext.getTenantIdAsObject(), id, txId,
                TenantContext.getCurrentUserId());
        return ResponseEntity.ok(ApiResponse.success(r.message(), r));
    }

    @DeleteMapping("/bank-accounts/{id}/transactions/{txId}")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Delete a wrongly imported statement line. Refused while the line is matched to a journal, and in a signed-off period. Returns the account with its restated balance.")
    public ResponseEntity<ApiResponse<BankAccountResponse>> deleteBankTransaction(
            @PathVariable UUID id, @PathVariable UUID txId) {
        return ResponseEntity.ok(ApiResponse.success("Statement line deleted",
                accountingService.deleteBankTransaction(TenantContext.getTenantIdAsObject(), id, txId,
                        TenantContext.getCurrentUserId())));
    }

    @PostMapping("/bank-accounts/{id}/transactions/{txId}/reconcile-new")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Reconcile a bank transaction by creating a new journal entry for it (no existing match — bank fees, direct debits, etc.)")
    public ResponseEntity<ApiResponse<BankTransactionResponse>> reconcileWithNewJournal(
            @PathVariable UUID id, @PathVariable UUID txId,
            @Valid @RequestBody ReconcileWithNewJournalRequest req) {
        return ResponseEntity.ok(ApiResponse.success("Transaction reconciled",
                accountingService.reconcileWithNewJournal(TenantContext.getTenantIdAsObject(), id, txId, req,
                        TenantContext.getCurrentUserId())));
    }

    // ── VAT ───────────────────────────────────────────────────────────────────

    @GetMapping("/vat-periods")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "List VAT periods")
    public ResponseEntity<ApiResponse<List<VatPeriodResponse>>> getVatPeriods() {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getVatPeriods(TenantContext.getTenantIdAsObject())));
    }

    @PostMapping("/vat-periods")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Open a new VAT period (only one OPEN period allowed at a time)")
    public ResponseEntity<ApiResponse<VatPeriodResponse>> createVatPeriod(
            @Valid @RequestBody CreateVatPeriodRequest req) {
        return ResponseEntity.status(201).body(ApiResponse.success("VAT period created",
                accountingService.createVatPeriod(TenantContext.getTenantIdAsObject(),
                        req.periodStart(), req.periodEnd())));
    }

    @GetMapping("/vat-periods/{id}/vat201")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "The VAT201 return for a period: VAT from the ledger, the entries made, every SARS box, and what stops it being attached or the period closed")
    public ResponseEntity<ApiResponse<Vat201ReturnResponse>> getVat201Return(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                vatReturns.get(TenantContext.getTenantIdAsObject(), id)));
    }

    @PutMapping("/vat-periods/{id}/vat201-entries")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Save the entries for the VAT201 boxes the ledger cannot supply. Open periods only. Takes the attachment off: attach again before closing.")
    public ResponseEntity<ApiResponse<Vat201ReturnResponse>> saveVat201Entries(
            @PathVariable UUID id, @RequestBody Vat201Rules.Entries entries) {
        return ResponseEntity.ok(ApiResponse.success("VAT201 entries saved",
                vatReturns.saveEntries(TenantContext.getTenantIdAsObject(), id, entries)));
    }

    @PostMapping("/vat-periods/{id}/attach-vat201")
    @PreAuthorize("hasAuthority('ACCOUNTING_MANAGE')")
    @Operation(summary = "Work out the VAT201 from the ledger and the saved entries and attach it to this period, using the period's own date range. Safe to call more than once — replaces, not accumulates. Refused while the return has problems.")
    public ResponseEntity<ApiResponse<VatPeriodResponse>> attachVat201ToPeriod(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("VAT201 result attached",
                vatReturns.attach(TenantContext.getTenantIdAsObject(), id)));
    }

    @PostMapping("/vat-periods/{id}/close")
    @PreAuthorize("hasAuthority('ACCOUNTING_ADMIN')")
    @Operation(summary = "Close a VAT period. Needs the period to have ended, a VAT201 attached that still agrees with the ledger, and no draft journals dated in it. A closed period takes no journals dated inside it.")
    public ResponseEntity<ApiResponse<VatPeriodResponse>> closeVatPeriod(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("VAT period closed",
                vatReturns.close(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())));
    }

    @PostMapping("/vat-periods/{id}/reopen")
    @PreAuthorize("hasAuthority('ACCOUNTING_PERIOD_REOPEN')")
    @Operation(summary = "Reopen a closed VAT period so a correction can be made, with the reason. The VAT201 must be attached again before it is closed again.")
    public ResponseEntity<ApiResponse<VatPeriodResponse>> reopenVatPeriod(
            @PathVariable UUID id, @RequestBody ReopenVatPeriodRequest req) {
        return ResponseEntity.ok(ApiResponse.success("VAT period reopened",
                vatReturns.reopen(TenantContext.getTenantIdAsObject(), id, req != null ? req.reason() : null,
                        TenantContext.getCurrentUserId())));
    }

    public record ReopenVatPeriodRequest(String reason) {}

    @GetMapping("/reports/vat201")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "VAT201 summary — output VAT, input VAT, net payable for a date range")
    public ResponseEntity<ApiResponse<Vat201Response>> getVat201(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getVat201(TenantContext.getTenantIdAsObject(), from, to)));
    }

    // ── Financial Reports ─────────────────────────────────────────────────────

    @GetMapping("/reports/profit-and-loss")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Profit & Loss statement for a date range")
    public ResponseEntity<ApiResponse<FinancialReportResponse>> getProfitAndLoss(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getProfitAndLoss(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping("/reports/profit-and-loss/comparative")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Profit & Loss for a period beside the previous period (PRIOR_PERIOD) or the same dates a year earlier (PRIOR_YEAR)")
    public ResponseEntity<ApiResponse<ComparativeReportResponse>> getProfitAndLossComparative(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam String compare) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getProfitAndLossComparative(TenantContext.getTenantIdAsObject(), from, to, compare)));
    }

    @GetMapping("/reports/general-ledger")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "General ledger of one account: brought forward, each posting with a running balance, and the closing balance. Switched-off accounts too; at most 5000 postings")
    public ResponseEntity<ApiResponse<GeneralLedgerResponse>> getGeneralLedger(
            @RequestParam String accountCode,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                generalLedger.report(TenantContext.getTenantIdAsObject(), accountCode, from, to)));
    }

    @GetMapping("/reports/trial-balance")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Trial balance as at a date. 'from' is the start of the financial year; balance-sheet accounts are cumulative to 'to'")
    public ResponseEntity<ApiResponse<FinancialReportResponse>> getTrialBalance(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getTrialBalance(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping("/reports/balance-sheet")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Balance sheet as at 'to' (every posted journal up to it, plus opening balances). 'from' is the start of the financial year: earlier profit goes to Retained Earnings")
    public ResponseEntity<ApiResponse<FinancialReportResponse>> getBalanceSheet(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getBalanceSheet(TenantContext.getTenantIdAsObject(), from, to)));
    }

    @GetMapping("/reports/drill-down")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Drill down from any P&L / Balance Sheet / Trial Balance line into the underlying posted journal lines for that account and date range")
    public ResponseEntity<ApiResponse<AccountDrillDownResponse>> getAccountDrillDown(
            @RequestParam String accountCode,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getAccountDrillDown(TenantContext.getTenantIdAsObject(), accountCode, from, to)));
    }

    @GetMapping("/reports/ar-aging")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Aged debtors report — outstanding invoices bucketed by days overdue")
    public ResponseEntity<ApiResponse<AgingReportResponse>> getArAging() {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getArAging(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/reports/profit-and-loss/pdf")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Download Profit & Loss as PDF")
    public ResponseEntity<byte[]> getProfitAndLossPdf(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        byte[] pdf = reportPdfService.generateProfitAndLoss(
                TenantContext.getTenantIdAsObject(), from, to);
        return pdfResponse(pdf, "profit-and-loss-" + from + "-to-" + to + ".pdf");
    }

    @GetMapping("/reports/balance-sheet/pdf")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Download Balance Sheet as PDF")
    public ResponseEntity<byte[]> getBalanceSheetPdf(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        byte[] pdf = reportPdfService.generateBalanceSheet(
                TenantContext.getTenantIdAsObject(), from, to);
        return pdfResponse(pdf, "balance-sheet-" + from + "-to-" + to + ".pdf");
    }

    @GetMapping("/reports/trial-balance/pdf")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Download Trial Balance as PDF")
    public ResponseEntity<byte[]> getTrialBalancePdf(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        byte[] pdf = reportPdfService.generateTrialBalance(
                TenantContext.getTenantIdAsObject(), from, to);
        return pdfResponse(pdf, "trial-balance-" + from + "-to-" + to + ".pdf");
    }

    @GetMapping("/reports/vat201/pdf")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Download VAT201 summary as PDF")
    public ResponseEntity<byte[]> getVat201Pdf(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        byte[] pdf = reportPdfService.generateVat201(
                TenantContext.getTenantIdAsObject(), from, to);
        return pdfResponse(pdf, "vat201-" + from + "-to-" + to + ".pdf");
    }

    @GetMapping("/reports/ar-aging/pdf")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Download AR aging report as PDF — no date range, always as-at-today like the JSON version")
    public ResponseEntity<byte[]> getArAgingPdf() {
        var tenantId = TenantContext.getTenantIdAsObject();
        byte[] pdf = reportPdfService.generateArAging(tenantId);
        return pdfResponse(pdf, "ar-aging-" + acctClock.today(tenantId) + ".pdf");
    }

    // ── Chart data endpoints ──────────────────────────────────────────────────

    @GetMapping("/reports/monthly-summary")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Monthly revenue vs expenses for the last N months — used for dashboard charts")
    public ResponseEntity<ApiResponse<List<MonthlySummaryResponse>>> getMonthlySummary(
            @RequestParam(defaultValue = "6") int months) {
        return ResponseEntity.ok(ApiResponse.success("Success",
                accountingService.getMonthlySummary(TenantContext.getTenantIdAsObject(), months)));
    }

    @GetMapping("/reports/ar-reconciliation/unposted")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Issued invoices with no journal in the ledger (up to 50, with the full count and total)")
    public ResponseEntity<ApiResponse<UnpostedInvoiceResponse>> getUnpostedInvoices() {
        return ResponseEntity.ok(ApiResponse.success("Success", subLedger.unpostedInvoices(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/reports/ar-reconciliation")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Accounts Receivable (1100) in the ledger against the open invoice balances, with the difference and likely causes")
    public ResponseEntity<ApiResponse<ArReconciliationResponse>> getArReconciliation() {
        return ResponseEntity.ok(ApiResponse.success("Success", subLedger.arReconciliation(TenantContext.getTenantIdAsObject())));
    }

    @GetMapping("/dashboard/position")
    @PreAuthorize("hasAuthority('ACCOUNTING_READ')")
    @Operation(summary = "Dashboard figures from the posted ledger: year-to-date profit, receivable, VAT payable, bank balances, drafts awaiting posting, failed postings")
    public ResponseEntity<ApiResponse<DashboardPositionResponse>> getDashboardPosition() {
        return ResponseEntity.ok(ApiResponse.success("Success", dashboard.position(TenantContext.getTenantIdAsObject())));
    }

    // ── Helper ────────────────────────────────────────────────────────────────

    private ResponseEntity<byte[]> pdfResponse(byte[] pdf, String filename) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.APPLICATION_PDF)
                .contentLength(pdf.length)
                .body(pdf);
    }
}