package za.co.handyflow.platform.accounting.application;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.accounting.application.internal.AccountingService;
import za.co.handyflow.platform.accounting.application.internal.LedgerPostingService;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/**
 * Public entry point for other modules that need to post real accounting
 * journal entries — matches the same pattern AccountingService itself
 * already relies on for its own cross-module calls (it injects a
 * CrmFacade rather than reaching into CRM's internal package directly).
 * <p>
 * WHY THIS EXISTS: before this class, there was no public way to create a
 * proper DRAFT->POSTED journal entry from outside the accounting module.
 * AP's ApService worked around that by hand-rolling raw JDBC INSERTs
 * directly into acc_journal_entries/acc_journal_lines, as 'POSTED', with
 * no review step and its own separate (now-redundant) number generator —
 * bypassing every validation AccountingService.createJournalEntry()
 * already does: balance checking, positive-amount checking, minimum
 * line count, and correct entry numbering via the real
 * JournalNumberGenerator. This facade is the fix — a thin pass-through,
 * not a reimplementation. All the actual logic and validation stays in
 * AccountingService; this class exists purely to expose it safely across
 * the module boundary.
 * <p>
 * Deliberately minimal — only what real callers actually need. Another
 * module takes its own journal back with reverseOnce(); drafting a
 * reversal by hand stays inside Accounting.
 * <p>
 * FIX: backlog 1.6/10.1 — added getAccounts(). POS's own batched
 * session-close posting needs to resolve account codes (1010/4000/2100)
 * to real account IDs, and the alternative — raw JDBC against
 * acc_accounts, mirroring AP's own findAccountByCode() — would replicate
 * the exact facade-bypass pattern backlog item 9.3 explicitly flags as
 * wrong elsewhere in the same review. A thin delegation here is the
 * correct fix, not a new pattern.
 */
@Service
@RequiredArgsConstructor
public class AccountingFacade {

    private final AccountingService accountingService;
    private final LedgerPostingService ledgerPosting;

    /**
     * Creates a DRAFT journal entry — validated (balanced, minimum 2
     * lines, at least one debit and one credit, positive amounts) and
     * correctly numbered via the real JournalNumberGenerator, exactly as
     * every other journal entry in the system is. Does NOT post it —
     * call postJournalEntry() separately once ready, which is what
     * actually locks it and makes it appear in reports.
     */
    public JournalEntryResponse createJournalEntry(TenantId tenantId, CreateJournalEntryRequest req) {
        return accountingService.createJournalEntry(tenantId, req);
    }

    /**
     * Creates and posts the journal for one business event, once (finance patch F3). Build the key with
     * {@link PostingKeys#of}. If the event was already posted, the existing journal is returned and nothing is posted.
     * Prefer this to createJournalEntry + postJournalEntry for anything that posts because something happened.
     */
    public JournalEntryResponse postOnce(TenantId tenantId, String sourceKey, CreateJournalEntryRequest req) {
        return accountingService.postOnce(tenantId, sourceKey, req);
    }

    /**
     * Like {@link #postOnce}, for postings that must never undo the business record they follow (finance patch F4). The
     * attempt runs in its own transaction; if it fails, the failure is kept in Accounting's posting-problems queue (with
     * the journal, so it can be retried) and the exception is rethrown for the caller to log. Use {@link #postOnce} where
     * a failed posting should stop the business action (AP approval and payment).
     */
    public record PostedEntry(UUID id, String entryNumber, java.time.LocalDate entryDate, String status, java.math.BigDecimal total) {
        public boolean isPosted() { return "POSTED".equals(status); }
    }

    /**
     * The live journal for a business event, if there is one, so the module that raised the event can confirm it reached the
     * ledger (a retry from Accounting's posting-problems queue does not tell the module). Read only. {@code status} is the
     * journal's own status; only POSTED means it is in the ledger (a DRAFT is waiting). Empty when there is none.
     */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public java.util.Optional<PostedEntry> findPostedEntry(TenantId tenantId, String sourceKey) {
        return accountingService.findLiveEntryBySourceKey(tenantId, sourceKey)
                .map(e -> new PostedEntry(e.getId(), e.getEntryNumber(), e.getEntryDate(), e.getStatus(), e.getTotalDebit()));
    }

    /**
     * Takes back the journal of a business event that was undone (a cancelled bill): posts its exact opposite, once for each {@code sourceKey}. Dated today, or on the
     * day of the original when that is later, and refused (409 PERIOD_LOCKED, VAT_PERIOD_CLOSED) when that day is closed. The original is marked REVERSED and both stay in
     * the books. When a person already reversed it in Accounting, that reversal is returned and nothing is posted; one that waits to be posted refuses (409 REVERSAL_WAITING).
     */
    public JournalEntryResponse reverseOnce(TenantId tenantId, UUID journalId, String sourceKey, String description, UUID by) {
        return accountingService.reverseOnce(tenantId, journalId, sourceKey, description, by);
    }

    /** Whether the VAT of that day is in a VAT period that is no longer open. False when no period covers the day: nothing was declared. */
    public boolean vatDeclared(TenantId tenantId, java.time.LocalDate day) { return accountingService.vatDeclared(tenantId, day); }

    public JournalEntryResponse postOnceOrRecord(TenantId tenantId, String sourceKey, CreateJournalEntryRequest req) {
        return ledgerPosting.postOnceOrRecord(tenantId, sourceKey, req);
    }

    /**
     * Records a posting that could not even be built (for example the chart of accounts is missing an account), so it
     * shows in the posting-problems queue instead of only in a log (finance patch F4). Never throws.
     */
    public void recordPostingFailure(TenantId tenantId, String sourceKey, String summary, String reason) {
        ledgerPosting.recordFailure(tenantId, sourceKey, summary, reason);
    }

    /**
     * Queues a failure that happened around a posting without replacing one the posting already queued (finance patch F4
     * follow-up). Never throws.
     */
    public void recordUnexpectedPostingFailure(TenantId tenantId, String sourceKey, String summary, Throwable cause) {
        ledgerPosting.recordUnexpectedFailure(tenantId, sourceKey, summary, cause);
    }

    /** Closes one open posting problem, because what it was for was undone. Does nothing when there is none. */
    public void dismissPostingFailure(TenantId tenantId, String sourceKey, String note, UUID by) { ledgerPosting.dismissOne(tenantId, sourceKey, note, by); }

    /** Closes the open posting problems of one kind of event that a module no longer posts, so that nobody retries them. */
    public int dismissKind(TenantId tenantId, String module, String event, String note, UUID by) { return ledgerPosting.dismissKind(tenantId, module, event, note, by); }

    /** The source keys of one module that need no journal any more: posted once, or their posting problem was closed by a person. */
    public java.util.Set<String> settledKeys(TenantId tenantId, String module) { return ledgerPosting.settledKeys(tenantId, module); }

    /**
     * Posts a DRAFT journal entry — locks it, makes it real. Throws
     * IllegalStateException if the entry isn't currently DRAFT (e.g.
     * already posted).
     */
    public JournalEntryResponse postJournalEntry(TenantId tenantId, UUID id) {
        return accountingService.postJournalEntry(tenantId, id);
    }

    /**
     * The tenant's active chart of accounts — seeds the standard SA
     * accounts on first call, same as AccountingService.getAccounts()
     * itself (this is a direct pass-through, not a reimplementation).
     * Callers resolve the account code(s) they need from the result
     * rather than this facade exposing a narrower "find by code" method —
     * keeps the facade's surface small and lets each caller decide what
     * it actually needs from the list.
     */
    public List<AccountResponse> getAccounts(TenantId tenantId) {
        return accountingService.getAccounts(tenantId);
    }

    /**
     * FIX: backlog 1.6 (Clinic payment posting) — resolves a bank
     * account's linked GL account id. Added rather than have Clinic (or
     * any future caller) reach into accounting's own
     * AccBankAccountRepository directly, which would repeat the exact
     * facade-bypass pattern this whole 1.6 effort exists to fix.
     * Mirrors exactly how InvoicingAccountingEventHandler already
     * resolves this internally (AccBankAccountRepository.findActiveById()
     * .getAccountId()) — this just exposes that same resolution as a
     * proper facade method for callers outside the accounting module.
     */
    public java.util.Optional<UUID> resolveBankAccountGL(TenantId tenantId, UUID bankAccountId) {
        return accountingService.resolveBankAccountGL(tenantId, bankAccountId);
    }

    /**
     * The tenant's active bank accounts, so another module can offer them in a picker (Clinic scheme payments, patch 0185) without
     * reaching into accounting's repositories. A bank account with a null {@code accountId()} is not linked to the ledger yet.
     */
    public List<za.co.handyflow.platform.accounting.dto.BankAccountResponse> getBankAccounts(TenantId tenantId) {
        return accountingService.getBankAccounts(tenantId);
    }
}
