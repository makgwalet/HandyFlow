package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.bookkeeping.domain.model.BkJournalEntry;
import za.co.handyflow.platform.bookkeeping.domain.model.BkJournalLine;
import za.co.handyflow.platform.bookkeeping.domain.model.BkPeriod;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkAccountRepository;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkClientRepository;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkJournalEntryRepository;
import za.co.handyflow.platform.bookkeeping.dto.BkJournalEntryResponse;
import za.co.handyflow.platform.bookkeeping.dto.CreateBkJournalEntryRequest;
import za.co.handyflow.platform.bookkeeping.dto.UpdateBkJournalEntryRequest;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A client's own journal — DRAFT -> POSTED lifecycle, mirroring {@code
 * accounting.AccountingService.createJournalEntry}'s exact validation
 * (each line carries exactly one of a debit or a credit amount; the
 * entry must balance) — PLUS a real control {@code accounting}'s own
 * tenant-level journal doesn't have: a new/edited entry is only allowed
 * in an OPEN period, resolved-or-created via {@link BkPeriodService},
 * matching {@code BkPeriod}'s own Javadoc intent.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BkJournalService {

    private final BkClientAccessService access;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final BkJournalEntryRepository journalEntryRepository;
    private final BkClientRepository clientRepository;
    private final BkAccountRepository accountRepository;
    private final BkPeriodService periodService;
    private final BkNumberGenerator numberGenerator;
    private final AuditTrailFacade trail;
    private final BkSettingsService settings;
    private final za.co.handyflow.platform.bookkeeping.domain.repository.BkBankTransactionRepository bankTransactions;

    @Transactional(readOnly = true)
    public Page<BkJournalEntryResponse> getJournalEntries(TenantId tenantId, UUID clientId, Pageable pageable) {
        return journalEntryRepository.findAllForClient(tenantId, clientId, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public BkJournalEntryResponse getJournalEntry(TenantId tenantId, UUID id) {
        return toResponse(findActive(tenantId, id));
    }

    public record JournalCheck(int journalsWithNegativeLines, java.util.List<String> entryNumbers) {}

    /** Read-only: journals already saved with a negative debit or credit (possible before 0521 refused them). Nothing is changed; up to 50 numbers are listed. */
    @Transactional(readOnly = true)
    public JournalCheck check(TenantId tenantId, UUID clientId) {
        access.require(tenantId, clientId);
        java.util.List<String> numbers = jdbc.queryForList("""
                SELECT DISTINCT e.entry_number FROM bk_journal_entries e JOIN bk_journal_lines l ON l.journal_entry_id = e.id
                 WHERE e.tenant_id = ? AND e.client_id = ? AND e.deleted_at IS NULL AND (l.debit_amount < 0 OR l.credit_amount < 0)
                 ORDER BY e.entry_number LIMIT 50""", String.class, tenantId.getValue(), clientId);
        return new JournalCheck(numbers.size(), numbers);
    }

    @Transactional
    public BkJournalEntryResponse createJournal(TenantId tenantId, UUID createdBy, CreateBkJournalEntryRequest req) {
        access.require(tenantId, req.clientId());
        clientRepository.findActiveById(tenantId, req.clientId())
                .orElseThrow(() -> new ResourceNotFoundException("BkClient", req.clientId().toString()));

        BkPeriod period = periodService.resolveOrCreate(tenantId, req.clientId(), req.entryDate());
        if (!period.isOpen()) {
            throw new IllegalStateException("Cannot create a journal entry — the " + period.getPeriodYear() + "/"
                    + period.getPeriodMonth() + " period for this client is CLOSED");
        }

        String entryNumber = numberGenerator.nextEntryNumber(tenantId);
        BkJournalEntry entry = BkJournalEntry.create(tenantId, req.clientId(), period.getId(), entryNumber,
                req.entryDate(), req.description(), req.reference(), req.entryType(), createdBy);

        int sortOrder = 0;
        for (CreateBkJournalEntryRequest.JournalLineRequest lineReq : req.lines()) {
            accountRepository.findActiveById(tenantId, lineReq.accountId())
                    .filter(a -> a.getClientId().equals(req.clientId()))
                    .orElseThrow(() -> new ResourceNotFoundException("BkAccount", lineReq.accountId().toString()));

            BigDecimal debit = lineReq.debitAmount() != null ? lineReq.debitAmount() : BigDecimal.ZERO;
            BigDecimal credit = lineReq.creditAmount() != null ? lineReq.creditAmount() : BigDecimal.ZERO;
            String amountProblem = BkJournalEditRules.amountProblem(debit, credit);
            if (amountProblem != null) throw new IllegalArgumentException(amountProblem);
            if (debit.signum() != 0 && credit.signum() != 0) {
                throw new IllegalArgumentException("A journal line cannot have both a debit and a credit amount");
            }
            if (debit.signum() == 0 && credit.signum() == 0) {
                throw new IllegalArgumentException("A journal line must have either a debit or a credit amount");
            }

            BkJournalLine line = debit.signum() != 0
                    ? BkJournalLine.debit(entry.getId(), lineReq.accountId(), debit, lineReq.description(), sortOrder)
                    : BkJournalLine.credit(entry.getId(), lineReq.accountId(), credit, lineReq.description(), sortOrder);
            entry.addLine(line);
            sortOrder++;
        }

        if (!entry.isBalanced()) {
            throw new IllegalStateException("Journal does not balance — total debit " + entry.getTotalDebit()
                    + " does not equal total credit " + entry.getTotalCredit());
        }

        journalEntryRepository.save(entry);
        trail.record(tenantId, "BK_JOURNAL_CREATED", "BK_JOURNAL", entry.getId(), Map.of(),
                Map.of("number", entryNumber, "client", req.clientId().toString(), "total", entry.getTotalDebit().toPlainString()));
        log.info("Bookkeeping journal entry created number={} client={} tenant={}", entryNumber, req.clientId(), tenantId);
        return toResponse(entry);
    }

    /**
     * Change a draft in place: date, words and lines. The number stays and the change is recorded with what it was before. Not for a posted journal (reverse
     * it), nor one a bank line points at, nor one in a closed month, nor into a closed month. Someone who edits another person's draft is then a preparer of it.
     */
    @Transactional
    public BkJournalEntryResponse update(TenantId tenantId, UUID id, UUID by, UpdateBkJournalEntryRequest req) {
        BkJournalEntry entry = findActive(tenantId, id);
        access.require(tenantId, entry.getClientId());
        int matched = 0;
        for (BkJournalLine l : entry.getLines()) if (bankTransactions.existsByJournalLine(tenantId, entry.getClientId(), l.getId())) matched++;
        String problem = BkJournalEditRules.statusProblem(entry.getStatus(), matched);
        if (problem == null) problem = BkJournalEditRules.linesProblem(req.lines().stream()
                .map(l -> new BkJournalEditRules.Line(l.debitAmount(), l.creditAmount())).toList());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "JOURNAL_EDIT_REFUSED");
        if (!periodService.findActive(tenantId, entry.getPeriodId()).isOpen()) {
            throw new HandyFlowException("This draft is in a closed month. Reopen the month to change it.", HttpStatus.CONFLICT, "JOURNAL_EDIT_REFUSED");
        }
        BkPeriod period = periodService.resolveOrCreate(tenantId, entry.getClientId(), req.entryDate());
        if (!period.isOpen()) {
            throw new HandyFlowException("The " + period.getPeriodYear() + "/" + period.getPeriodMonth() + " month for this client is closed, so the date cannot move into it.",
                    HttpStatus.CONFLICT, "JOURNAL_EDIT_REFUSED");
        }
        List<BkJournalLine> newLines = new java.util.ArrayList<>();
        int sortOrder = 0;
        for (CreateBkJournalEntryRequest.JournalLineRequest lineReq : req.lines()) {
            accountRepository.findActiveById(tenantId, lineReq.accountId())
                    .filter(a -> a.getClientId().equals(entry.getClientId()))
                    .orElseThrow(() -> new ResourceNotFoundException("BkAccount", lineReq.accountId().toString()));
            BigDecimal debit = lineReq.debitAmount() != null ? lineReq.debitAmount() : BigDecimal.ZERO;
            BigDecimal credit = lineReq.creditAmount() != null ? lineReq.creditAmount() : BigDecimal.ZERO;
            newLines.add(debit.signum() != 0
                    ? BkJournalLine.debit(entry.getId(), lineReq.accountId(), debit, lineReq.description(), sortOrder)
                    : BkJournalLine.credit(entry.getId(), lineReq.accountId(), credit, lineReq.description(), sortOrder));
            sortOrder++;
        }
        Map<String, Object> before = new java.util.HashMap<>();
        before.put("date", String.valueOf(entry.getEntryDate()));
        before.put("description", String.valueOf(entry.getDescription()));
        before.put("reference", String.valueOf(entry.getReference()));
        before.put("lines", entry.getLines().size());
        before.put("total", entry.getTotalDebit().toPlainString());
        entry.edit(period.getId(), req.entryDate(), req.description(), req.reference(), newLines, by);
        journalEntryRepository.save(entry);
        Map<String, Object> after = new java.util.HashMap<>();
        after.put("number", entry.getEntryNumber());
        after.put("date", String.valueOf(entry.getEntryDate()));
        after.put("description", String.valueOf(entry.getDescription()));
        after.put("reference", String.valueOf(entry.getReference()));
        after.put("lines", entry.getLines().size());
        after.put("total", entry.getTotalDebit().toPlainString());
        after.put("editedBy", String.valueOf(by));
        after.put("createdBy", String.valueOf(entry.getCreatedBy()));
        trail.record(tenantId, "BK_JOURNAL_EDITED", "BK_JOURNAL", entry.getId(), before, after);
        log.info("Bookkeeping draft journal {} edited tenant={}", entry.getEntryNumber(), tenantId);
        return toResponse(entry);
    }

    /**
     * Post an entry that reconciliation has just made from a bank line: the bookkeeper is acting on the bank statement, not
     * approving their own journal, so the preparer rule does not apply. Who posted it is still recorded.
     */
    @Transactional
    public BkJournalEntryResponse postJournalEntry(TenantId tenantId, UUID id) {
        return doPost(tenantId, id, TenantContext.getCurrentUserId(), false, null);
    }

    /** Post a journal a person prepared: with the business's switch on, the preparer posting it must say why. */
    @Transactional
    public BkJournalEntryResponse postJournalEntry(TenantId tenantId, UUID id, UUID postedBy, String reason) {
        BkJournalEntry entry = findActive(tenantId, id);
        boolean self = BkJournalRules.isSelf(entry.getCreatedBy(), postedBy) || BkJournalRules.isSelf(entry.getLastEditedBy(), postedBy);
        String why = reason == null ? null : reason.trim();
        String problem = BkJournalRules.selfPostProblem(settings.journalSeparationOn(tenantId), self, why);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "SELF_POST_NEEDS_REASON");
        return doPost(tenantId, id, postedBy, self, why);
    }

    private BkJournalEntryResponse doPost(TenantId tenantId, UUID id, UUID postedBy, boolean self, String why) {
        BkJournalEntry entry = findActive(tenantId, id);
        BkPeriod period = periodService.findActive(tenantId, entry.getPeriodId());
        if (!period.isOpen()) {
            throw new IllegalStateException("Cannot post — the period this entry belongs to is CLOSED");
        }
        entry.post(postedBy, self, why);
        journalEntryRepository.save(entry);
        trail.record(tenantId, "BK_JOURNAL_POSTED", "BK_JOURNAL", entry.getId(), Map.of("status", "DRAFT"),
                Map.of("status", "POSTED", "number", entry.getEntryNumber(), "createdBy", String.valueOf(entry.getCreatedBy()),
                        "postedBy", String.valueOf(postedBy), "selfPosted", self,
                        "reason", self && why != null ? why : ""));
        log.info("Bookkeeping journal entry posted number={} tenant={}", entry.getEntryNumber(), tenantId);
        return toResponse(entry);
    }

    /**
     * Reverse a posted journal with a new posted journal that swaps every debit and credit. Nothing is edited or deleted: the two are linked, the reason is kept
     * on the reversal, and the whole thing is recorded in the audit trail. The person doing it has made and posted the reversal alone, so it is recorded as
     * self-posted with the reason they gave. At most one reversal per journal; a reversal cannot itself be reversed.
     */
    @Transactional
    public BkJournalEntryResponse reverse(TenantId tenantId, UUID id, UUID by, LocalDate date, String reason) {
        BkJournalEntry original = findActive(tenantId, id);
        access.require(tenantId, original.getClientId());
        LocalDate on = date != null ? date : original.getEntryDate();
        boolean periodOpen = periodService.resolveOrCreate(tenantId, original.getClientId(), on).isOpen();
        int matched = 0;
        for (BkJournalLine l : original.getLines()) if (bankTransactions.existsByJournalLine(tenantId, original.getClientId(), l.getId())) matched++;
        String problem = BkReversalRules.problem(new BkReversalRules.Check(original.getStatus(), original.getReversesEntryId() != null,
                original.getReversedByEntryId() != null, matched, reason, original.getEntryDate(), on, periodOpen));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "REVERSAL_NOT_ALLOWED");
        String why = reason.trim();

        BkPeriod period = periodService.resolveOrCreate(tenantId, original.getClientId(), on);
        String number = numberGenerator.nextEntryNumber(tenantId);
        BkJournalEntry rev = BkJournalEntry.create(tenantId, original.getClientId(), period.getId(), number, on,
                "Reversal of " + original.getEntryNumber() + (original.getDescription() == null || original.getDescription().isBlank() ? "" : ": " + original.getDescription()),
                "REVERSAL OF " + original.getEntryNumber(), "MANUAL", by);
        rev.markReversalOf(original.getId(), why);
        int sort = 0;
        for (BkJournalLine l : original.getLines()) {
            String d = "Reversal: " + (l.getDescription() == null ? "" : l.getDescription());
            rev.addLine(l.getDebitAmount().signum() != 0 ? BkJournalLine.credit(rev.getId(), l.getAccountId(), l.getDebitAmount(), d, sort++)
                    : BkJournalLine.debit(rev.getId(), l.getAccountId(), l.getCreditAmount(), d, sort++));
        }
        if (!rev.isBalanced()) throw new IllegalStateException("The reversal does not balance");
        journalEntryRepository.save(rev);
        original.markReversedBy(rev.getId());
        journalEntryRepository.save(original);
        rev.post(by, true, why);
        journalEntryRepository.save(rev);
        trail.record(tenantId, "BK_JOURNAL_REVERSED", "BK_JOURNAL", original.getId(), Map.of("status", "POSTED"),
                Map.of("original", original.getEntryNumber(), "reversal", number, "reversalDate", on.toString(), "by", String.valueOf(by), "reason", why,
                        "total", rev.getTotalDebit().toPlainString()));
        log.info("Bookkeeping journal {} reversed by {} tenant={}", original.getEntryNumber(), number, tenantId);
        return toResponse(rev);
    }

    /**
     * Deletes a draft journal (soft delete: the row stays with a deleted time, and the audit trail records who and why). Lets a wrong draft, such as opening
     * balances or a closing journal, be thrown away and made again. Posted journals are not deleted; reverse them.
     */
    @Transactional
    public void discard(TenantId tenantId, UUID id, UUID by, String reason) {
        BkJournalEntry entry = findActive(tenantId, id);
        access.require(tenantId, entry.getClientId());
        int matched = 0;
        for (BkJournalLine l : entry.getLines()) if (bankTransactions.existsByJournalLine(tenantId, entry.getClientId(), l.getId())) matched++;
        String problem = BkDiscardRules.problem(entry.getStatus(), matched);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "DISCARD_NOT_ALLOWED");
        entry.discard();
        journalEntryRepository.save(entry);
        trail.record(tenantId, "BK_JOURNAL_DISCARDED", "BK_JOURNAL", entry.getId(), Map.of("status", "DRAFT"),
                Map.of("number", entry.getEntryNumber(), "by", String.valueOf(by), "reason", reason == null ? "" : reason.trim(),
                        "total", entry.getTotalDebit().toPlainString()));
        log.info("Bookkeeping draft journal {} deleted tenant={}", entry.getEntryNumber(), tenantId);
    }

    BkJournalEntry findActive(TenantId tenantId, UUID id) {
        return journalEntryRepository.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("BkJournalEntry", id.toString()));
    }

    private BkJournalEntryResponse toResponse(BkJournalEntry e) {
        List<BkJournalEntryResponse.JournalLineResponse> lines = e.getLines().stream()
                .map(l -> new BkJournalEntryResponse.JournalLineResponse(
                        l.getId(), l.getAccountId(), l.getDescription(), l.getDebitAmount(), l.getCreditAmount(), l.getSortOrder()))
                .toList();
        return new BkJournalEntryResponse(e.getId(), e.getClientId(), e.getPeriodId(), e.getEntryNumber(), e.getEntryDate(),
                e.getDescription(), e.getReference(), e.getEntryType(), e.getStatus(), e.getTotalDebit(), e.getTotalCredit(),
                e.getCreatedBy(), e.getCreatedAt(), e.getPostedAt(), lines, e.getPostedBy(), e.isSelfPosted(), e.getSelfPostReason(),
                e.getReversesEntryId(), e.getReversedByEntryId(), e.getReversalReason());
    }
}
