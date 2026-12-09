package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.bookkeeping.domain.model.BkBankAccount;
import za.co.handyflow.platform.bookkeeping.domain.model.BkBankTransaction;
import za.co.handyflow.platform.bookkeeping.domain.model.BkJournalEntry;
import za.co.handyflow.platform.bookkeeping.domain.model.BkJournalLine;
import za.co.handyflow.platform.bookkeeping.domain.model.BkStatementImport;
import za.co.handyflow.platform.bookkeeping.domain.model.BkStatementParser;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkBankAccountRepository;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkBankTransactionRepository;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkJournalEntryRepository;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkJournalLineRepository;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkStatementImportRepository;
import za.co.handyflow.platform.bookkeeping.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A client's own bank-feed import and reconciliation — mirrors {@code
 * accounting.AccountingService}'s own {@code importBankTransactions} /
 * {@code getMatchCandidates} / {@code reconcileTransaction}/{@code
 * reconcileWithNewJournal} shape (per {@code BkBankTransaction}'s own
 * Javadoc), scoped additionally by {@code clientId}.
 * <p>
 * KNOWN SIMPLIFICATION, FLAGGED NOT SILENTLY GUESSED: the real {@code
 * AccountingService} source could not be read directly this session (the
 * {@code accounting} module isn't checked out in this sandbox) — this is
 * a faithful reproduction of the behaviour described in the build brief
 * (base64-decode, skip header row, parse Date/Description/Reference/Amount,
 * signed amount -> transactionType + always-positive amount, running
 * balance carried forward from the bank account's own current balance,
 * duplicate-skip-not-error, ±30-day exact-match-first candidate search),
 * not a byte-for-byte port of code that was never actually read.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BkBankTransactionService {

    private static final int MATCH_WINDOW_DAYS = 30;

    private final BkBankTransactionRepository transactionRepository;
    private final BkBankAccountRepository bankAccountRepository;
    private final BkJournalEntryRepository journalEntryRepository;
    private final BkJournalLineRepository journalLineRepository;
    private final BkJournalService journalService;
    private final BkStatementImportRepository importRepository;
    private final AuditTrailFacade trail;
    private final BkPeriodService periodService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Page<BkBankTransactionResponse> getTransactions(TenantId tenantId, UUID clientId, UUID bankAccountId, Pageable pageable) {
        if (bankAccountId != null) {
            return transactionRepository.findByBankAccount(tenantId, clientId, bankAccountId, pageable).map(this::toResponse);
        }
        return transactionRepository.findAllForClient(tenantId, clientId, pageable).map(this::toResponse);
    }

    /**
     * CSV import: base64-decode, skip the header row, parse {@code
     * Date,Description,Reference,Amount} columns. A signed amount becomes
     * an always-positive {@code amount} plus a derived {@code
     * transactionType} (positive -> CREDIT/money in, negative ->
     * DEBIT/money out). The running balance is carried forward from the
     * bank account's own current balance, in CSV row order, and the bank
     * account's balance is updated to the final running total. A row
     * that exactly duplicates an already-imported one (same date, amount,
     * description on this bank account) is silently skipped, not an
     * import error — matching {@code AccBankTransaction}'s own confirmed
     * duplicate-skip-not-error semantics.
     */
    @Transactional
    public ImportBkTransactionsResponse importTransactions(TenantId tenantId, UUID clientId, ImportBkTransactionsRequest req) {
        BkBankAccount bankAccount = findActiveBankAccount(tenantId, clientId, req.bankAccountId());

        byte[] fileBytes;
        try {
            fileBytes = Base64.getDecoder().decode(req.csvBase64());
        } catch (IllegalArgumentException e) {
            throw new HandyFlowException("csvBase64 is not valid base64", HttpStatus.BAD_REQUEST, "INVALID_CSV_ENCODING");
        }
        String sha = sha256(fileBytes);
        importRepository.findByFile(tenantId, bankAccount.getId(), sha).ifPresent(prev -> {
            throw new HandyFlowException("This exact file was already imported on " + prev.getCreatedAt().toString().substring(0, 10)
                    + ". Nothing was imported.", HttpStatus.CONFLICT, "DUPLICATE_STATEMENT_FILE");
        });
        String csv = new String(fileBytes, StandardCharsets.UTF_8);

        List<BkStatementParser.Row> rows;
        try {
            rows = BkStatementParser.parse(csv);
        } catch (BkStatementParser.StatementException e) {
            throw new HandyFlowException(e.getMessage(), HttpStatus.BAD_REQUEST, "INVALID_STATEMENT");
        }
        int totalRows = rows.size(), imported = 0, skippedDuplicates = 0;
        BigDecimal runningBalance = bankAccount.getCurrentBalance();

        // Count, don't just compare: a line already held is skipped once per time it is already held, so a re-sent
        // statement adds nothing but two real payments with the same text on one day both come in.
        List<BkImportRules.Key> keys = new ArrayList<>();
        for (BkStatementParser.Row row : rows) {
            keys.add(new BkImportRules.Key(row.date(), row.amount().abs(), row.amount().signum() >= 0 ? "CREDIT" : "DEBIT", row.description()));
        }
        boolean[] isNew = BkImportRules.keep(keys, k -> (int) transactionRepository.countMatching(tenantId, clientId,
                bankAccount.getId(), k.date(), k.amount(), k.type(), k.description()));

        BkStatementImport batch = importRepository.save(BkStatementImport.create(tenantId, clientId, bankAccount.getId(),
                sha, totalRows, TenantContext.getCurrentUserId()));

        for (int i = 0; i < rows.size(); i++) {
            BkStatementParser.Row row = rows.get(i);
            BkImportRules.Key key = keys.get(i);
            if (!isNew[i]) {
                skippedDuplicates++;
                continue;
            }
            runningBalance = "CREDIT".equals(key.type()) ? runningBalance.add(key.amount()) : runningBalance.subtract(key.amount());

            BkBankTransaction transaction = BkBankTransaction.create(tenantId, clientId, bankAccount.getId(),
                    row.date(), row.description(), row.reference(), key.amount(), key.type(), runningBalance);
            transaction.markImportedBy(batch.getId());
            transactionRepository.save(transaction);
            imported++;
        }
        batch.setCounts(imported, skippedDuplicates);
        importRepository.save(batch);
        trail.record(tenantId, "BK_STATEMENT_IMPORTED", "BK_STATEMENT_IMPORT", batch.getId(), Map.of(),
                Map.of("client", clientId.toString(), "bankAccount", bankAccount.getId().toString(), "rows", totalRows,
                        "imported", imported, "skipped", skippedDuplicates));

        bankAccount.updateBalance(runningBalance);
        bankAccountRepository.save(bankAccount);

        log.info("Bank transactions imported client={} tenant={} bankAccount={} imported={} skippedDuplicates={} totalRows={}",
                clientId, tenantId.getValue(), bankAccount.getId(), imported, skippedDuplicates, totalRows);
        return new ImportBkTransactionsResponse(imported, skippedDuplicates, totalRows);
    }

    /**
     * ±30-day, exact-match-first candidate search: scans this client's
     * POSTED journal entries within the window, looks at each entry's own
     * line(s) posted against the bank account's linked {@code BkAccount},
     * excludes lines already linked to some other bank transaction, and
     * flags a candidate {@code exactMatch} when both the amount and the
     * entry date match the transaction exactly.
     */
    @Transactional(readOnly = true)
    public List<MatchCandidateResponse> getMatchCandidates(TenantId tenantId, UUID clientId, UUID transactionId) {
        BkBankTransaction transaction = transactionRepository.findById(transactionId)
                .filter(t -> t.getTenantId().getValue().equals(tenantId.getValue()) && t.getClientId().equals(clientId))
                .orElseThrow(() -> new ResourceNotFoundException("BkBankTransaction", transactionId.toString()));

        BkBankAccount bankAccount = findActiveBankAccount(tenantId, clientId, transaction.getBankAccountId());
        if (bankAccount.getAccountId() == null) {
            return List.of(); // not yet linked to a chart-of-accounts line — nothing to match against
        }

        LocalDate from = transaction.getTransactionDate().minusDays(MATCH_WINDOW_DAYS);
        LocalDate to = transaction.getTransactionDate().plusDays(MATCH_WINDOW_DAYS);
        List<BkJournalEntry> candidateEntries = journalEntryRepository.findPostedInRangeForClient(tenantId, clientId, from, to);
        Set<UUID> linkedLineIds = Set.copyOf(transactionRepository.findLinkedJournalLineIds(tenantId, clientId));

        boolean expectDebit = "CREDIT".equals(transaction.getTransactionType()); // bank inflow -> debit to the bank's own GL account

        List<MatchCandidateResponse> candidates = new ArrayList<>();
        for (BkJournalEntry entry : candidateEntries) {
            for (BkJournalLine line : entry.getLines()) {
                if (!line.getAccountId().equals(bankAccount.getAccountId())) continue;
                if (linkedLineIds.contains(line.getId())) continue;

                BigDecimal lineAmount = expectDebit ? line.getDebitAmount() : line.getCreditAmount();
                if (lineAmount == null || lineAmount.signum() == 0) continue;

                boolean exactMatch = lineAmount.compareTo(transaction.getAmount()) == 0
                        && entry.getEntryDate().equals(transaction.getTransactionDate());

                candidates.add(new MatchCandidateResponse(line.getId(), entry.getId(), entry.getEntryNumber(),
                        entry.getEntryDate(), entry.getDescription(), lineAmount, exactMatch));
            }
        }

        return candidates.stream()
                .sorted(Comparator.comparing(MatchCandidateResponse::exactMatch).reversed()
                        .thenComparing(c -> Math.abs(c.entryDate().toEpochDay() - transaction.getTransactionDate().toEpochDay())))
                .toList();
    }

    @Transactional
    public BkBankTransactionResponse reconcileTransaction(TenantId tenantId, UUID clientId, UUID transactionId, UUID journalLineId) {
        BkBankTransaction transaction = findOwnedTransaction(tenantId, clientId, transactionId);
        BkJournalLine line = journalLineRepository.findByIdForClient(tenantId, clientId, journalLineId)
                .orElseThrow(() -> new ResourceNotFoundException("BkJournalLine", journalLineId.toString()));
        BkBankAccount bankAccount = findActiveBankAccount(tenantId, clientId, transaction.getBankAccountId());
        BkJournalEntry entry = journalEntryRepository.findActiveById(tenantId, line.getJournalEntryId())
                .orElseThrow(() -> new ResourceNotFoundException("BkJournalEntry", line.getJournalEntryId().toString()));

        String problem = BkReconcileRules.problem(new BkReconcileRules.Check(transaction.getTransactionType(),
                transaction.getAmount(), bankAccount.getAccountId(), line.getAccountId(), line.getDebitAmount(),
                line.getCreditAmount(), "POSTED".equals(entry.getStatus()),
                transactionRepository.existsByJournalLine(tenantId, clientId, journalLineId)));
        if (problem != null) {
            throw new HandyFlowException(problem, HttpStatus.CONFLICT, "RECONCILE_NOT_ALLOWED");
        }

        transaction.reconcile(journalLineId);
        transactionRepository.save(transaction);
        trail.record(tenantId, "BK_BANK_RECONCILED", "BK_BANK_TRANSACTION", transactionId, Map.of("reconciled", false),
                Map.of("reconciled", true, "journalLine", journalLineId.toString(), "amount", transaction.getAmount().toPlainString()));
        log.info("Bank transaction reconciled id={} against journalLine={} client={} tenant={}",
                transactionId, journalLineId, clientId, tenantId.getValue());
        return toResponse(transaction);
    }

    /**
     * Reconciles by creating a brand-new balanced 2-line journal entry on
     * the fly (the bank-linked {@code BkAccount} on one side, the caller-
     * supplied contra account on the other) via {@link BkJournalService},
     * posts it immediately, and links the transaction to the resulting
     * line — for a bank movement with no existing matching entry yet.
     */
    @Transactional
    public BkBankTransactionResponse reconcileWithNewJournal(TenantId tenantId, UUID clientId, UUID transactionId,
                                                               UUID createdBy, ReconcileBkTransactionWithNewJournalRequest req) {
        BkBankTransaction transaction = findOwnedTransaction(tenantId, clientId, transactionId);
        BkBankAccount bankAccount = findActiveBankAccount(tenantId, clientId, transaction.getBankAccountId());
        if (bankAccount.getAccountId() == null) {
            throw new IllegalStateException("This bank account isn't linked to a chart-of-accounts line yet");
        }

        String description = req.description() != null ? req.description() : transaction.getDescription();
        boolean isCredit = "CREDIT".equals(transaction.getTransactionType()); // money in -> debit the bank account

        CreateBkJournalEntryRequest.JournalLineRequest bankLine = new CreateBkJournalEntryRequest.JournalLineRequest(
                bankAccount.getAccountId(), description, isCredit ? transaction.getAmount() : null, isCredit ? null : transaction.getAmount());
        CreateBkJournalEntryRequest.JournalLineRequest contraLine = new CreateBkJournalEntryRequest.JournalLineRequest(
                req.contraAccountId(), description, isCredit ? null : transaction.getAmount(), isCredit ? transaction.getAmount() : null);

        CreateBkJournalEntryRequest journalReq = new CreateBkJournalEntryRequest(clientId, transaction.getTransactionDate(),
                description, transaction.getReference(), "MANUAL", List.of(bankLine, contraLine));

        BkJournalEntryResponse created = journalService.createJournal(tenantId, createdBy, journalReq);
        journalService.postJournalEntry(tenantId, created.id());

        UUID newBankLineId = created.lines().stream()
                .filter(l -> l.accountId().equals(bankAccount.getAccountId()))
                .findFirst()
                .map(BkJournalEntryResponse.JournalLineResponse::id)
                .orElseThrow(() -> new IllegalStateException("Failed to resolve the newly-created bank-side journal line"));

        transaction.reconcile(newBankLineId);
        transaction.markBookedJournal(created.id());
        transactionRepository.save(transaction);
        trail.record(tenantId, "BK_BANK_RECONCILED", "BK_BANK_TRANSACTION", transactionId, Map.of("reconciled", false),
                Map.of("reconciled", true, "journalLine", newBankLineId.toString(), "newJournal", created.entryNumber(),
                        "amount", transaction.getAmount().toPlainString()));
        log.info("Bank transaction reconciled with new journal id={} entry={} client={} tenant={}",
                transactionId, created.entryNumber(), clientId, tenantId.getValue());
        return toResponse(transaction);
    }

    public record SplitPart(UUID accountId, BigDecimal amount, String note) {}

    /**
     * Books one bank line over several accounts: one posted journal with a single bank-side line for the whole amount and one line per part, and the bank
     * line is matched to the bank-side line. The parts must add up to the bank line exactly; nothing is rounded for the person. It is recorded like any
     * categorisation, so Undo categorisation reverses the whole journal.
     */
    @Transactional
    public BkBankTransactionResponse reconcileSplit(TenantId tenantId, UUID clientId, UUID transactionId, UUID createdBy, String description, List<SplitPart> parts) {
        BkBankTransaction transaction = findOwnedTransaction(tenantId, clientId, transactionId);
        BkBankAccount bankAccount = findActiveBankAccount(tenantId, clientId, transaction.getBankAccountId());
        List<BkSplitRules.Part> check = parts == null ? null : parts.stream().map(p -> new BkSplitRules.Part(p.accountId(), p.amount())).toList();
        String problem = BkSplitRules.problem(transaction.getAmount(), bankAccount.getAccountId(), transaction.isReconciled(), check);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "SPLIT_NOT_ALLOWED");

        String text = description != null && !description.isBlank() ? description.trim() : transaction.getDescription();
        boolean isCredit = "CREDIT".equals(transaction.getTransactionType()); // money in -> debit the bank account
        List<CreateBkJournalEntryRequest.JournalLineRequest> lines = new java.util.ArrayList<>();
        lines.add(new CreateBkJournalEntryRequest.JournalLineRequest(bankAccount.getAccountId(), text,
                isCredit ? transaction.getAmount() : null, isCredit ? null : transaction.getAmount()));
        for (SplitPart p : parts) {
            String note = p.note() != null && !p.note().isBlank() ? p.note().trim() : text;
            lines.add(new CreateBkJournalEntryRequest.JournalLineRequest(p.accountId(), note, isCredit ? null : p.amount(), isCredit ? p.amount() : null));
        }
        BkJournalEntryResponse created = journalService.createJournal(tenantId, createdBy, new CreateBkJournalEntryRequest(clientId,
                transaction.getTransactionDate(), text, transaction.getReference(), "MANUAL", lines));
        journalService.postJournalEntry(tenantId, created.id());

        UUID bankSideLine = created.lines().stream().filter(l -> l.accountId().equals(bankAccount.getAccountId())).findFirst()
                .map(BkJournalEntryResponse.JournalLineResponse::id)
                .orElseThrow(() -> new IllegalStateException("Failed to resolve the newly-created bank-side journal line"));
        transaction.reconcile(bankSideLine);
        transaction.markBookedJournal(created.id());
        transactionRepository.save(transaction);
        trail.record(tenantId, "BK_BANK_RECONCILED_SPLIT", "BK_BANK_TRANSACTION", transactionId, Map.of("reconciled", false),
                Map.of("reconciled", true, "journalLine", bankSideLine.toString(), "newJournal", created.entryNumber(),
                        "amount", transaction.getAmount().toPlainString(), "parts", String.valueOf(parts.size())));
        log.info("Bank transaction split over {} accounts id={} entry={} client={} tenant={}", parts.size(), transactionId, created.entryNumber(), clientId, tenantId.getValue());
        return toResponse(transaction);
    }

    public record UnmatchResult(BkBankTransactionResponse transaction, boolean reconciliationNeedsSigning, String advice) {}
    public record UndoResult(BkBankTransactionResponse transaction, String reversalNumber, boolean reconciliationNeedsSigning, String advice) {}

    /**
     * Takes a matched line back out of its match. Only the match is removed: the journal stays exactly as it is, and can be matched again. A month that is
     * closed is refused. If that month's bank reconciliation had been signed off, the person is told to sign it off again.
     */
    @Transactional
    public UnmatchResult unmatch(TenantId tenantId, UUID clientId, UUID transactionId, UUID by, String reason) {
        BkBankTransaction tx = findOwnedTransaction(tenantId, clientId, transactionId);
        boolean monthOpen = periodService.resolveOrCreate(tenantId, clientId, tx.getTransactionDate()).isOpen();
        String problem = BkUnmatchRules.problem(tx.isReconciled(), monthOpen, reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "UNMATCH_NOT_ALLOWED");
        UUID wasLine = tx.getJournalLineId();
        boolean signed = signedReconciliationExists(tenantId, tx);
        tx.unreconcile();
        transactionRepository.save(tx);
        trail.record(tenantId, "BK_BANK_UNMATCHED", "BK_BANK_TRANSACTION", transactionId,
                Map.of("reconciled", true, "journalLine", String.valueOf(wasLine)),
                Map.of("reconciled", false, "by", String.valueOf(by), "reason", reason.trim(), "amount", tx.getAmount().toPlainString(), "signedReconciliationAffected", signed));
        log.info("Bank transaction unmatched id={} client={} tenant={}", transactionId, clientId, tenantId.getValue());
        return new UnmatchResult(toResponse(tx), signed, BkUnmatchRules.advice(signed));
    }

    /**
     * Undoes a categorisation: removes the match and reverses the journal that this very line created, in one step. A line matched to a journal that already
     * existed (or categorised before this was recorded) is refused: that journal was not made from the line, so only the match can be removed.
     */
    @Transactional
    public UndoResult undoCategorisation(TenantId tenantId, UUID clientId, UUID transactionId, UUID by, String reason) {
        BkBankTransaction tx = findOwnedTransaction(tenantId, clientId, transactionId);
        UUID booked = tx.getBookedJournalId();
        if (tx.isReconciled() && booked == null) {
            throw new HandyFlowException("This line was matched to a journal that was not made from it, so the journal is left alone. Use Unmatch to remove the match.",
                    HttpStatus.CONFLICT, "UNDO_NOT_AVAILABLE");
        }
        UnmatchResult un = unmatch(tenantId, clientId, transactionId, by, reason);
        BkJournalEntryResponse rev = journalService.reverse(tenantId, booked, by, null, reason);
        return new UndoResult(un.transaction(), rev.entryNumber(), un.reconciliationNeedsSigning(), un.advice());
    }

    public record DeleteResult(BigDecimal accountBalance, boolean reconciliationNeedsSigning, String advice) {}

    /**
     * Deletes an imported bank line that should not be there (for example imported twice). Only an unmatched line in an open month, with no open client
     * query about it and a reason. The line is removed (it is not an accounting record: no journal is touched), the bank account's balance is put back by
     * the amount, and the audit trail keeps everything the line said. The "balance after" of lines imported later is moved by the same amount.
     */
    @Transactional
    public DeleteResult deleteLine(TenantId tenantId, UUID clientId, UUID transactionId, UUID by, String reason) {
        BkBankTransaction tx = findOwnedTransaction(tenantId, clientId, transactionId);
        boolean monthOpen = periodService.resolveOrCreate(tenantId, clientId, tx.getTransactionDate()).isOpen();
        Long q = jdbc.queryForObject("SELECT count(*) FROM bk_client_queries WHERE tenant_id = ? AND client_id = ? AND transaction_id = ? AND status = 'OPEN'",
                Long.class, tenantId.getValue(), clientId, transactionId);
        String problem = BkBankLineDeleteRules.problem(tx.isReconciled(), monthOpen, q == null ? 0 : q.intValue(), reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "BANK_LINE_DELETE_NOT_ALLOWED");
        BkBankAccount account = findActiveBankAccount(tenantId, clientId, tx.getBankAccountId());
        boolean signed = signedReconciliationExists(tenantId, tx);
        BigDecimal back = BkBalanceRules.shiftOnDelete(tx.getTransactionType(), tx.getAmount());
        account.updateBalance(account.getCurrentBalance().add(back));
        bankAccountRepository.save(account);
        // The "balance after" of every line imported after this one carried this line in it, so each moves by the same amount.
        jdbc.update("UPDATE bk_bank_transactions SET balance_after = balance_after + ? WHERE tenant_id = ? AND bank_account_id = ? AND created_at > ? AND id <> ? AND balance_after IS NOT NULL",
                back, tenantId.getValue(), tx.getBankAccountId(), java.sql.Timestamp.from(tx.getCreatedAt()), transactionId);
        java.util.Map<String, Object> before = new java.util.HashMap<>();
        before.put("date", String.valueOf(tx.getTransactionDate()));
        before.put("description", String.valueOf(tx.getDescription()));
        before.put("reference", String.valueOf(tx.getReference()));
        before.put("amount", tx.getAmount().toPlainString());
        before.put("type", tx.getTransactionType());
        before.put("bankAccountId", String.valueOf(tx.getBankAccountId()));
        before.put("importId", String.valueOf(tx.getImportId()));
        transactionRepository.delete(tx);
        trail.record(tenantId, "BK_BANK_LINE_DELETED", "BK_BANK_TRANSACTION", transactionId, before,
                java.util.Map.of("by", String.valueOf(by), "reason", reason.trim(), "accountBalance", account.getCurrentBalance().toPlainString()));
        log.info("Bookkeeping bank line deleted id={} client={} tenant={}", transactionId, clientId, tenantId);
        return new DeleteResult(account.getCurrentBalance(), signed, BkUnmatchRules.advice(signed));
    }

    private boolean signedReconciliationExists(TenantId tenantId, BkBankTransaction tx) {
        Long n = jdbc.queryForObject("SELECT count(*) FROM bk_reconciliations WHERE tenant_id = ? AND bank_account_id = ? AND period_year = ? AND period_month = ? AND superseded_at IS NULL",
                Long.class, tenantId.getValue(), tx.getBankAccountId(), tx.getTransactionDate().getYear(), tx.getTransactionDate().getMonthValue());
        return n != null && n > 0;
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private BkBankTransaction findOwnedTransaction(TenantId tenantId, UUID clientId, UUID transactionId) {
        return transactionRepository.findById(transactionId)
                .filter(t -> t.getTenantId().getValue().equals(tenantId.getValue()) && t.getClientId().equals(clientId))
                .orElseThrow(() -> new ResourceNotFoundException("BkBankTransaction", transactionId.toString()));
    }

    private BkBankAccount findActiveBankAccount(TenantId tenantId, UUID clientId, UUID bankAccountId) {
        return bankAccountRepository.findActiveById(tenantId, bankAccountId)
                .filter(b -> b.getClientId().equals(clientId))
                .orElseThrow(() -> new ResourceNotFoundException("BkBankAccount", bankAccountId.toString()));
    }

    private BkBankTransactionResponse toResponse(BkBankTransaction t) {
        return new BkBankTransactionResponse(t.getId(), t.getClientId(), t.getBankAccountId(), t.getTransactionDate(),
                t.getDescription(), t.getReference(), t.getAmount(), t.getTransactionType(), t.getBalanceAfter(),
                t.isReconciled(), t.getReconciledAt(), t.getJournalLineId(), t.getCreatedAt(), t.getBookedJournalId());
    }
}
