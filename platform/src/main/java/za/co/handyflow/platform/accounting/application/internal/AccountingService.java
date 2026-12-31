package za.co.handyflow.platform.accounting.application.internal;

import za.co.handyflow.platform.accounting.domain.rules.AccountRules;
import za.co.handyflow.platform.accounting.domain.rules.AggregateRules;
import za.co.handyflow.platform.accounting.domain.rules.BankLineRules;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.domain.model.*;
import za.co.handyflow.platform.accounting.domain.repository.*;
import za.co.handyflow.platform.accounting.domain.rules.BankMatchRules;
import za.co.handyflow.platform.accounting.domain.rules.BankStatementRules;
import za.co.handyflow.platform.accounting.domain.rules.JournalInputRules;
import za.co.handyflow.platform.accounting.domain.rules.ListFilterRules;
import za.co.handyflow.platform.accounting.domain.rules.PositionReportRules;
import za.co.handyflow.platform.accounting.domain.rules.ReportPeriodRules;
import za.co.handyflow.platform.accounting.domain.rules.VatReturnRules;
import za.co.handyflow.platform.accounting.dto.*;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.accounting.dto.MonthlySummaryResponse;
import java.time.YearMonth;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountingService {

    private final AccAccountRepository         accountRepo;
    private final AccJournalEntryRepository    journalRepo;
    private final AccBankAccountRepository     bankAccountRepo;
    private final AccBankTransactionRepository bankTxRepo;
    private final AccVatPeriodRepository       vatPeriodRepo;
    private final ChartOfAccountsSeeder        coaSeeder;
    private final JournalNumberGenerator       numberGen;
    // Finance patch F5: no journal dated on or before the lock date is created or posted, whoever asks.
    private final PeriodLockService            periodLock;
    private final InvoicingFacade               invoicingFacade;
    private final CrmFacade                     crmFacade;
    private final EmailService                  emailService;
    // Finance patch F12: a bank account signed off through a date takes no new statement lines dated on or before it.
    private final AccBankReconciliationRepository bankRecRepo;
    // Finance patch F24: lines may carry a cost centre, department, branch or project.
    private final CostCentreService            costCentres;
    // Finance patch F28: lines without a cost centre are tagged by the business's own rules.
    private final TagRuleService               tagRules;
    private final za.co.handyflow.platform.shared.SeparationOfDutiesChecker duties;

    // Field injection keeps the constructor as it was. Without a calendar (a plain `new`) the default business zone applies.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    // The ledger added up in the database (audit section 6, item 9). Without it (a plain `new`) no report can be run.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LedgerAggregates aggregates;

    // The running balance on statement lines, kept in date order (audit section 2). Without it (a plain `new`) a line gets
    // the balance after the last one entered.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private BankBalances bankBalances;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.audittrail.application.AuditTrailFacade auditTrail;

    private LedgerAggregates aggregates() {
        if (aggregates == null) throw new IllegalStateException("The ledger totals are not available");
        return aggregates;
    }

    // Where the financial year starts (audit finding 1.5). Without it (a plain `new`) the year starts in January.
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private AccountingSettings settings;

    /** The start of the financial year for a report as at {@code to}, when the caller did not give one. */
    private LocalDate financialYearStart(TenantId tenantId, LocalDate from, LocalDate to) {
        if (from != null) return from;
        int month = settings != null ? settings.financialYearStartMonth(tenantId)
                : za.co.handyflow.platform.accounting.domain.rules.FinancialYearRules.DEFAULT_START_MONTH;
        return za.co.handyflow.platform.accounting.domain.rules.FinancialYearRules.startOf(to, month);
    }

    /** The company's business day today (its own time zone, not the server's). */
    private LocalDate today(TenantId tenantId) {
        return za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId);
    }

    // ── Chart of Accounts ─────────────────────────────────────────────────────

    @Transactional
    public List<AccountResponse> getAccounts(TenantId tenantId) {
        coaSeeder.seedForTenant(tenantId);
        return accountRepo.findAllActive(tenantId).stream().map(this::toAccountResponse).toList();
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> getAccountsByType(TenantId tenantId, String type) {
        return accountRepo.findByType(tenantId, type).stream().map(this::toAccountResponse).toList();
    }

    private static final Set<String> VALID_ACCOUNT_TYPES =
            Set.of("ASSET", "LIABILITY", "EQUITY", "INCOME", "EXPENSE");

    @Transactional
    public AccountResponse createAccount(TenantId tenantId, CreateAccountRequest req) {
        coaSeeder.seedForTenant(tenantId); // same "ensure seeded first" pattern createJournalEntry() already uses

        if (!VALID_ACCOUNT_TYPES.contains(req.accountType())) {
            throw new IllegalArgumentException(
                    "accountType must be one of " + VALID_ACCOUNT_TYPES);
        }
        String codeProblem = AccountRules.codeProblem(req.accountCode());
        if (codeProblem == null) codeProblem = AccountRules.nameProblem(req.accountName());
        if (codeProblem != null) throw new IllegalArgumentException(codeProblem);
        // Switched-off accounts count too: the code is unique for the company whether the account is on or off.
        String newCode = AccountRules.normaliseCode(req.accountCode());
        boolean codeExists = accountRepo.findAllIncludingInactive(tenantId).stream()
                .anyMatch(a -> a.getAccountCode().equals(newCode));
        if (codeExists) {
            throw new IllegalArgumentException("Account code '" + newCode + "' already exists");
        }

        // isSystem=false — distinguishes custom accounts from the 47
        // seeded ones, in case future logic ever needs to (e.g. blocking
        // edits/deletes on seeded accounts but allowing them on custom
        // ones — not built here, just kept possible).
        AccAccount account = AccAccount.create(tenantId, newCode, req.accountName().trim(),
                req.accountType(), req.accountSubtype(), false, req.description());
        accountRepo.save(account);
        log.info("Created custom account={} code={} tenant={}", account.getId(), req.accountCode(), tenantId);
        return toAccountResponse(account);
    }

    // ── Journal Entries ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<JournalEntryResponse> getJournalEntries(TenantId tenantId,
                                                        String status, Pageable pageable) {
        Map<UUID, AccAccount> accountMap = accountRepo.findAllIncludingInactive(tenantId)
                .stream().collect(Collectors.toMap(AccAccount::getId, a -> a));
        return journalRepo.findAllActive(tenantId, status, pageable)
                .map(e -> toJournalResponse(e, accountMap));
    }

    /**
     * The journal list with search and filters (audit finding 1.9): by status, date range, text in the number,
     * description or reference, and the account a journal touches. Newest first; the page size is capped.
     */
    @Transactional(readOnly = true)
    public Page<JournalEntryResponse> searchJournalEntries(TenantId tenantId, String status, LocalDate from, LocalDate to,
                                                           String q, UUID accountId, int page, int size) {
        String dateProblem = ListFilterRules.dateProblem(from, to);
        if (dateProblem != null) throw new IllegalArgumentException(dateProblem);
        Map<UUID, AccAccount> accountMap = accountRepo.findAllIncludingInactive(tenantId)
                .stream().collect(Collectors.toMap(AccAccount::getId, a -> a));
        Pageable pageable = PageRequest.of(ListFilterRules.pageIndex(page), ListFilterRules.pageSize(size),
                Sort.by(Sort.Direction.DESC, "entryDate").and(Sort.by(Sort.Direction.DESC, "createdAt")));
        return journalRepo.findFiltered(tenantId, ListFilterRules.journalStatus(status),
                        ListFilterRules.fromOrMin(from), ListFilterRules.toOrMax(to), ListFilterRules.likePattern(q),
                        accountId == null, accountId != null ? accountId : ListFilterRules.NO_ACCOUNT, pageable)
                .map(e -> toJournalResponse(e, accountMap));
    }

    @Transactional
    public JournalEntryResponse createJournalEntry(TenantId tenantId,
                                                   CreateJournalEntryRequest req) {
        return createJournalEntry(tenantId, req, null);
    }

    // createdBy is the person making the journal (the Journal Entries screen, a reconciliation with a new journal);
    // null for journals the system makes. See AccJournalEntry.create and JournalReviewRules (finance patch F2).
    @Transactional
    public JournalEntryResponse createJournalEntry(TenantId tenantId,
                                                   CreateJournalEntryRequest req,
                                                   UUID createdBy) {
        return createJournalEntry(tenantId, req, createdBy, null);
    }

    /** The cost centre for each line: the one the poster gave, else the first matching tag rule's, else none. */
    private List<UUID> autoTag(TenantId tenantId, CreateJournalEntryRequest req) {
        List<UUID> out = new ArrayList<>();
        boolean needs = req.lines().stream().anyMatch(l -> l.costCentreId() == null);
        List<TagRules.Rule> rules = needs ? tagRules.activeRules(tenantId) : List.of();
        Map<UUID, AccAccount> accounts = rules.isEmpty() ? Map.of()
                : accountRepo.findAllActive(tenantId).stream().collect(Collectors.toMap(AccAccount::getId, a -> a));
        for (var lr : req.lines()) {
            UUID centre = lr.costCentreId();
            AccAccount acc = accounts.get(lr.accountId());
            if (centre == null && acc != null) {
                TagRules.Rule r = TagRules.pick(rules, new TagRules.Line(acc.getAccountCode(), acc.getAccountType(), lr.description(),
                        req.description(), req.reference(), req.entryType(), null));
                if (r != null) centre = r.costCentreId();
            }
            out.add(centre);
        }
        return out;
    }

    /** Everything that must be true of a journal request before it is saved, new or edited. Returns the cost centre for each line. */
    private List<UUID> checkJournalRequest(TenantId tenantId, CreateJournalEntryRequest req) {
        coaSeeder.seedForTenant(tenantId);
        periodLock.requireOpen(tenantId, req.entryDate());

        if (req.lines() == null || req.lines().size() < 2)
            throw new IllegalArgumentException("Journal entry requires at least 2 lines");

        boolean hasDebit  = req.lines().stream().anyMatch(l ->
                l.debitAmount()  != null && l.debitAmount().compareTo(BigDecimal.ZERO)  > 0);
        boolean hasCredit = req.lines().stream().anyMatch(l ->
                l.creditAmount() != null && l.creditAmount().compareTo(BigDecimal.ZERO) > 0);
        if (!hasDebit || !hasCredit)
            throw new IllegalArgumentException(
                    "Journal entry must have at least one debit and one credit line");

        for (int li = 0; li < req.lines().size(); li++) {
            var lr = req.lines().get(li);
            BigDecimal d = lr.debitAmount()  != null ? lr.debitAmount()  : BigDecimal.ZERO;
            BigDecimal c = lr.creditAmount() != null ? lr.creditAmount() : BigDecimal.ZERO;
            if (d.compareTo(BigDecimal.ZERO) < 0 || c.compareTo(BigDecimal.ZERO) < 0)
                throw new IllegalArgumentException("Journal line amounts must be positive");
            // A line with BOTH a debit and a credit filled in used to
            // silently lose the credit value entirely — the line-building
            // logic below picks debit-only whenever debit > 0, discarding
            // whatever credit was also entered without any error. Caught
            // live: the frontend summed both columns independently and
            // said "Balanced" for an entry the backend then rejected for
            // a reason the UI never explained. Rejecting explicitly here,
            // before any data gets thrown away, instead of after.
            if (d.compareTo(BigDecimal.ZERO) > 0 && c.compareTo(BigDecimal.ZERO) > 0)
                throw new IllegalArgumentException(
                        "Line " + (li + 1) + " has both a debit and a credit amount — "
                                + "each line must be one or the other, not both");
        }

        // Audit 1.8: a known entry type, every line on an active account of this company, amounts in whole cents.
        Set<UUID> usableAccounts = accountRepo.findAllActive(tenantId).stream().map(AccAccount::getId).collect(Collectors.toSet());
        String inputProblem = JournalInputRules.problem(req.entryType(), usableAccounts, req.lines().stream()
                .map(l -> new JournalInputRules.Line(l.accountId(), l.debitAmount(), l.creditAmount())).toList());
        if (inputProblem != null) throw new IllegalArgumentException(inputProblem);

        // F28: a line the poster left untagged takes the first matching rule's cost centre (income and expense lines only).
        List<UUID> centreFor = autoTag(tenantId, req);
        costCentres.requireUsable(tenantId, centreFor);
        return centreFor;
    }

    /**
     * Edits a draft journal a person made: new date, description, reference, type and lines, checked exactly like a new journal.
     * The editor becomes its maker, so they cannot also post it. System drafts and drafted reversals are refused.
     */
    @Transactional
    public JournalEntryResponse updateDraft(TenantId tenantId, UUID id, CreateJournalEntryRequest req, UUID editedBy) {
        AccJournalEntry entry = journalRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("JournalEntry", id.toString()));
        String problem = JournalInputRules.editProblem(entry.getStatus(), entry.getSourceKey(), entry.getReversesEntryId(), entry.getEntryNumber());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "NOT_EDITABLE");
        periodLock.requireOpen(tenantId, entry.getEntryDate());
        List<UUID> centreFor = checkJournalRequest(tenantId, req);
        Map<String, Object> before = new java.util.LinkedHashMap<>();
        before.put("entryDate", String.valueOf(entry.getEntryDate())); before.put("description", entry.getDescription());
        before.put("totalDebit", String.valueOf(entry.getTotalDebit())); before.put("lines", entry.getLines().size());

        entry.replaceContent(req.entryDate(), req.description(), req.reference(), req.entryType(), editedBy);
        int i = 0;
        for (var lr : req.lines()) {
            BigDecimal debit  = lr.debitAmount()  != null ? lr.debitAmount()  : BigDecimal.ZERO;
            BigDecimal credit = lr.creditAmount() != null ? lr.creditAmount() : BigDecimal.ZERO;
            AccJournalLine line = debit.compareTo(BigDecimal.ZERO) > 0
                    ? AccJournalLine.debit(tenantId.getValue(),  entry.getId(), lr.accountId(), debit,  lr.description(), i)
                    : AccJournalLine.credit(tenantId.getValue(), entry.getId(), lr.accountId(), credit, lr.description(), i);
            line.withCostCentre(centreFor.get(i));
            entry.addLine(line);
            i++;
        }
        if (!entry.isBalanced())
            throw new IllegalArgumentException("Journal does not balance — debits R" + entry.getTotalDebit() + " ≠ credits R" + entry.getTotalCredit());
        journalRepo.save(entry);
        log.info("Edited draft journal entry={} tenant={} by={}", entry.getEntryNumber(), tenantId, editedBy);
        if (auditTrail != null) {
            Map<String, Object> after = new java.util.LinkedHashMap<>();
            after.put("entryDate", String.valueOf(entry.getEntryDate())); after.put("description", entry.getDescription());
            after.put("totalDebit", String.valueOf(entry.getTotalDebit())); after.put("lines", entry.getLines().size());
            auditTrail.record(tenantId, "JOURNAL_DRAFT_EDITED", "JOURNAL_ENTRY", entry.getId(), before, after);
        }
        Map<UUID, AccAccount> accountMap = accountRepo.findAllIncludingInactive(tenantId)
                .stream().collect(Collectors.toMap(AccAccount::getId, a -> a));
        return toJournalResponse(entry, accountMap);
    }

    private JournalEntryResponse createJournalEntry(TenantId tenantId, CreateJournalEntryRequest req,
                                                    UUID createdBy, String sourceKey) {
        List<UUID> centreFor = checkJournalRequest(tenantId, req);

        String entryNumber = numberGen.next(tenantId, req.entryDate());
        AccJournalEntry entry = AccJournalEntry.create(
                tenantId, entryNumber, req.entryDate(),
                req.description(), req.reference(), req.entryType(), createdBy);
        if (sourceKey != null) entry.markSource(sourceKey);
        journalRepo.save(entry);

        int i = 0;
        for (var lr : req.lines()) {
            BigDecimal debit  = lr.debitAmount()  != null ? lr.debitAmount()  : BigDecimal.ZERO;
            BigDecimal credit = lr.creditAmount() != null ? lr.creditAmount() : BigDecimal.ZERO;
            AccJournalLine line = debit.compareTo(BigDecimal.ZERO) > 0
                    ? AccJournalLine.debit(tenantId.getValue(),  entry.getId(), lr.accountId(), debit,  lr.description(), i)
                    : AccJournalLine.credit(tenantId.getValue(), entry.getId(), lr.accountId(), credit, lr.description(), i);
            line.withCostCentre(centreFor.get(i));
            entry.addLine(line);
            i++;
        }

        if (!entry.isBalanced())
            throw new IllegalArgumentException(
                    "Journal does not balance — debits R" + entry.getTotalDebit() +
                            " ≠ credits R" + entry.getTotalCredit());

        journalRepo.save(entry);
        log.info("Created journal entry={} tenant={} createdBy={}", entryNumber, tenantId, createdBy);

        Map<UUID, AccAccount> accountMap = accountRepo.findAllIncludingInactive(tenantId)
                .stream().collect(Collectors.toMap(AccAccount::getId, a -> a));
        return toJournalResponse(entry, accountMap);
    }

    /**
     * The system's post, for journals the system made from a transaction approved where it started (issued invoice,
     * approved bill or expense claim, credit note, POS session). Finance patch F2: a journal a person made is refused here,
     * because it must be posted by a different person through {@link #postJournalEntryWithReview}.
     */
    @Transactional
    public JournalEntryResponse postJournalEntry(TenantId tenantId, UUID id) {
        AccJournalEntry entry = journalRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("JournalEntry", id.toString()));
        if (entry.getCreatedBy() != null || entry.getReversesEntryId() != null)
            throw new HandyFlowException(
                    "This journal was made by a person — a different person must post it from Journal Entries",
                    HttpStatus.CONFLICT, "NEEDS_REVIEW");
        return doPost(tenantId, entry, null);
    }

    /**
     * Posts the journal for one business event exactly once (finance patch F3). When a live journal already exists for
     * {@code sourceKey} (see PostingKeys) it is returned and nothing new is posted, so a redelivered event, a retried
     * approval or a second payment run cannot post the same thing twice. A journal that was reversed no longer counts.
     * The database's unique index on the key is the backstop if two posts race.
     */
    @Transactional
    public Optional<AccJournalEntry> findLiveEntryBySourceKey(TenantId tenantId, String sourceKey) {
        return journalRepo.findLiveBySourceKey(tenantId, za.co.handyflow.platform.accounting.application.PostingKeys.check(sourceKey));
    }

    public JournalEntryResponse postOnce(TenantId tenantId, String sourceKey, CreateJournalEntryRequest req) {
        String key = za.co.handyflow.platform.accounting.application.PostingKeys.check(sourceKey);
        AccJournalEntry existing = journalRepo.findLiveBySourceKey(tenantId, key).orElse(null);
        if (existing != null) {
            if ("DRAFT".equals(existing.getStatus())) {
                log.info("Posting the waiting draft={} for source={} tenant={}", existing.getEntryNumber(), key, tenantId);
                return doPost(tenantId, existing, null);
            }
            log.info("Already posted source={} as entry={} tenant={} — not posted again", key, existing.getEntryNumber(), tenantId);
            Map<UUID, AccAccount> accountMap = accountRepo.findAllIncludingInactive(tenantId)
                    .stream().collect(Collectors.toMap(AccAccount::getId, a -> a));
            return toJournalResponse(existing, accountMap);
        }
        JournalEntryResponse created = createJournalEntry(tenantId, req, null, key);
        AccJournalEntry entry = journalRepo.findActiveById(tenantId, created.id())
                .orElseThrow(() -> new ResourceNotFoundException("JournalEntry", created.id().toString()));
        return doPost(tenantId, entry, null);
    }

    /**
     * A person posts a draft: what POST /journal-entries/{id}/post calls. The person who made the journal cannot post it
     * (JournalReviewRules). Posting a drafted reversal marks the journal it reverses as REVERSED.
     * <p>
     * Journals with no maker (made by the system, or by a person before makers were recorded) may be posted by anyone
     * allowed to post; this is a going-forward control, not a lockout of existing drafts.
     */
    @Transactional
    public JournalEntryResponse postJournalEntryWithReview(TenantId tenantId, UUID id, UUID postedBy) {
        AccJournalEntry entry = journalRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("JournalEntry", id.toString()));
        // A journal made by a person needs a poster we know. The maker may not post it when someone else could;
        // when nobody else holds the posting permission the business could not post at all, so it is allowed and logged.
        if (entry.getCreatedBy() != null && postedBy == null)
            throw new HandyFlowException(JournalReviewRules.postProblem(entry.getCreatedBy(), null), HttpStatus.BAD_REQUEST, "SAME_PERSON");
        duties.require(tenantId, "ACCOUNTING_ADMIN", entry.getCreatedBy(), postedBy,
                "You made this journal, so a different person must post it", "JOURNAL", entry.getId(), "journal=" + entry.getEntryNumber());
        return doPost(tenantId, entry, postedBy);
    }

    /** Discards a draft journal (finance patch F2), e.g. a reversal the reviewer will not post. Posted journals are reversed, never discarded. */
    @Transactional
    public void discardDraft(TenantId tenantId, UUID id, UUID discardedBy) {
        AccJournalEntry entry = journalRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("JournalEntry", id.toString()));
        String discardProblem = JournalInputRules.discardProblem(entry.getSourceKey(), entry.getEntryNumber());
        if (discardProblem != null) throw new HandyFlowException(discardProblem, HttpStatus.CONFLICT, "SYSTEM_DRAFT");
        entry.discard();
        journalRepo.save(entry);
        log.info("Discarded draft journal entry={} tenant={} by={}", entry.getEntryNumber(), tenantId, discardedBy);
    }

    private JournalEntryResponse doPost(TenantId tenantId, AccJournalEntry entry, UUID postedBy) {
        if (!"DRAFT".equals(entry.getStatus()))
            throw new IllegalStateException(
                    "Only DRAFT entries can be posted — current status: " + entry.getStatus());
        periodLock.requireOpen(tenantId, entry.getEntryDate());
        AccJournalEntry original = null;
        if (entry.getReversesEntryId() != null) {
            original = journalRepo.findActiveById(tenantId, entry.getReversesEntryId()).orElse(null);
            String problem = JournalReviewRules.postReversalProblem(original != null ? original.getStatus() : null);
            if (problem != null) throw new IllegalStateException(problem);
        }
        entry.post(postedBy);
        journalRepo.save(entry);
        if (original != null) {
            original.markReversed(entry.getEntryNumber());
            journalRepo.save(original);
            log.info("Posted reversal={} of entry={} by={}", entry.getEntryNumber(), original.getEntryNumber(), postedBy);
        } else {
            log.info("Posted journal entry={} by={}", entry.getEntryNumber(), postedBy);
        }
        Map<UUID, AccAccount> accountMap = accountRepo.findAllIncludingInactive(tenantId)
                .stream().collect(Collectors.toMap(AccAccount::getId, a -> a));
        return toJournalResponse(entry, accountMap);
    }

    @Transactional(readOnly = true)
    public java.util.Optional<java.util.UUID> resolveBankAccountGL(TenantId tenantId, java.util.UUID bankAccountId) {
        // A closed bank account takes no new postings from other modules.
        return bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .filter(AccBankAccount::isActive)
                .map(AccBankAccount::getAccountId);
    }

    /** See {@code AccountingFacade.reverseOnce}. A system journal: the check by a second person happened in the module that asks for it. */
    @Transactional
    public JournalEntryResponse reverseOnce(TenantId tenantId, UUID journalId, String sourceKey, String description, UUID by) {
        String key = za.co.handyflow.platform.accounting.application.PostingKeys.check(sourceKey);
        Map<UUID, AccAccount> accountMap = accountRepo.findAllIncludingInactive(tenantId).stream().collect(Collectors.toMap(AccAccount::getId, a -> a));
        AccJournalEntry already = journalRepo.findLiveBySourceKey(tenantId, key).orElse(null);
        if (already != null) return toJournalResponse(already, accountMap);

        AccJournalEntry original = journalRepo.findActiveById(tenantId, journalId).orElseThrow(() -> new ResourceNotFoundException("JournalEntry", journalId.toString()));
        AccJournalEntry other = journalRepo.findReversalOf(tenantId, journalId).orElse(null);
        if (other != null && "REVERSED".equals(original.getStatus())) {
            log.info("Entry={} was already reversed by={} tenant={}: nothing posted for source={}", original.getEntryNumber(), other.getEntryNumber(), tenantId, key);
            return toJournalResponse(other, accountMap);
        }
        if (other != null)
            throw new HandyFlowException("Reversal " + other.getEntryNumber() + " of journal " + original.getEntryNumber() + " is waiting under Accounting, Journal entries. Post or discard it first",
                    HttpStatus.CONFLICT, "REVERSAL_WAITING");
        if (!"POSTED".equals(original.getStatus()))
            throw new HandyFlowException("Journal " + original.getEntryNumber() + " is not posted, so it cannot be reversed", HttpStatus.CONFLICT, "JOURNAL_NOT_POSTED");

        LocalDate today = today(tenantId), date = original.getEntryDate().isAfter(today) ? original.getEntryDate() : today;
        periodLock.requireOpen(tenantId, date);
        AccJournalEntry reversal = AccJournalEntry.create(tenantId, numberGen.next(tenantId, date), date, description, "REV-" + original.getEntryNumber(), "ADJUSTMENT", null);
        reversal.markAsReversalOf(original.getId());
        reversal.markSource(key);
        journalRepo.save(reversal);
        mirrorLines(tenantId, original, reversal);
        journalRepo.save(reversal);
        return doPost(tenantId, reversal, by);
    }

    /** True when a VAT period that covers the day has been closed or submitted. */
    @Transactional(readOnly = true)
    public boolean vatDeclared(TenantId tenantId, LocalDate day) {
        return vatPeriodRepo.findAll(tenantId).stream().anyMatch(p -> p.getPeriodStart() != null && p.getPeriodEnd() != null
                && !day.isBefore(p.getPeriodStart()) && !day.isAfter(p.getPeriodEnd()) && !"OPEN".equals(p.getStatus()));
    }

    /** Every line of the original on the reversal, with debit and credit swapped and the same cost centre. */
    private static void mirrorLines(TenantId tenantId, AccJournalEntry original, AccJournalEntry reversal) {
        int i = 0;
        for (AccJournalLine origLine : original.getLines()) {
            AccJournalLine reversalLine;
            if (origLine.getDebitAmount().compareTo(BigDecimal.ZERO) > 0) {
                reversalLine = AccJournalLine.credit(tenantId.getValue(), reversal.getId(),
                        origLine.getAccountId(), origLine.getDebitAmount(),
                        "Reversal: " + origLine.getDescription(), i);
            } else {
                reversalLine = AccJournalLine.debit(tenantId.getValue(), reversal.getId(),
                        origLine.getAccountId(), origLine.getCreditAmount(),
                        "Reversal: " + origLine.getDescription(), i);
            }
            reversalLine.withCostCentre(origLine.getCostCentreId());
            reversal.addLine(reversalLine);
            i++;
        }
    }

    /**
     * Drafts the reversal of a posted journal (finance patch F2). Before this, the reversal was posted at once by whoever
     * clicked Reverse; now it is a draft made by {@code requestedBy} that a different person posts, and the original is
     * marked REVERSED only then. One reversal per journal.
     */
    @Transactional
    public JournalEntryResponse reverseJournalEntry(TenantId tenantId, UUID id,
                                                    LocalDate reversalDate, UUID requestedBy) {
        AccJournalEntry original = journalRepo.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("JournalEntry", id.toString()));
        String pending = journalRepo.findReversalOf(tenantId, id).map(AccJournalEntry::getEntryNumber).orElse(null);
        String problem = JournalReviewRules.reversalProblem(original.getStatus(), pending);
        if (problem != null) throw new IllegalStateException(problem);

        LocalDate date = reversalDate != null ? reversalDate : today(tenantId);
        periodLock.requireOpen(tenantId, date);
        String reversalNumber = numberGen.next(tenantId, date);

        AccJournalEntry reversal = AccJournalEntry.create(
                tenantId, reversalNumber, date,
                "REVERSAL of " + original.getEntryNumber() + ": " + original.getDescription(),
                "REV-" + original.getEntryNumber(), "ADJUSTMENT", requestedBy);
        reversal.markAsReversalOf(original.getId());
        journalRepo.save(reversal);

        mirrorLines(tenantId, original, reversal);
        journalRepo.save(reversal);

        log.info("Drafted reversal={} of entry={} by={}", reversalNumber, original.getEntryNumber(), requestedBy);
        Map<UUID, AccAccount> accountMap = accountRepo.findAllIncludingInactive(tenantId)
                .stream().collect(Collectors.toMap(AccAccount::getId, a -> a));
        return toJournalResponse(reversal, accountMap);
    }

    // ── Bank Accounts ─────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<BankAccountResponse> getBankAccounts(TenantId tenantId) {
        return bankAccountRepo.findAllActive(tenantId).stream().map(this::toBankAccountResponse).toList();
    }

    @Transactional
    public BankAccountResponse createBankAccount(TenantId tenantId, CreateBankAccountRequest req) {
        AccBankAccount bank = AccBankAccount.create(tenantId, req.bankName(),
                req.accountName(), req.accountNumber(), req.branchCode(), req.accountType());
        bankAccountRepo.save(bank);
        log.info("Created bank account={} tenant={}", bank.getId(), tenantId);
        return toBankAccountResponse(bank);
    }

    // See AccBankAccount.linkAccount()'s own comment for why this exists —
    // create() never sets accountId, so every bank account needs this
    // (or an equivalent) called at least once before reconciliation's
    // match-candidates search can work at all.
    @Transactional
    public BankAccountResponse linkBankAccount(TenantId tenantId, UUID bankAccountId, LinkBankAccountRequest req) {
        AccBankAccount bank = bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        accountRepo.findByTenantAndId(tenantId, req.accountId())
                .orElseThrow(() -> new ResourceNotFoundException("Account", req.accountId().toString()));

        bank.linkAccount(req.accountId());
        bankAccountRepo.save(bank);
        log.info("Linked bank account={} to GL account={}", bankAccountId, req.accountId());
        return toBankAccountResponse(bank);
    }

    // threshold == null clears it, disabling low-balance alerting for
    // this account rather than erroring — see setLowBalanceThreshold()'s
    // own comment on AccBankAccount.
    @Transactional
    public BankAccountResponse updateLowBalanceThreshold(TenantId tenantId, UUID bankAccountId,
                                                         SetLowBalanceThresholdRequest req) {
        AccBankAccount bank = bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        if (req.threshold() != null && req.threshold().compareTo(BigDecimal.ZERO) < 0)
            throw new IllegalArgumentException("Threshold cannot be negative");

        bank.setLowBalanceThreshold(req.threshold());
        bankAccountRepo.save(bank);
        log.info("Set low-balance threshold={} for bank account={}", req.threshold(), bankAccountId);
        return toBankAccountResponse(bank);
    }

    @Transactional
    public BankAccountResponse addTransaction(TenantId tenantId, UUID bankAccountId,
                                              AddBankTransactionRequest req) {
        // The type must be CREDIT or DEBIT (anything else used to be booked as money out), in whole cents.
        String lineProblem = BankLineRules.addProblem(req.transactionType(), req.amount());
        if (lineProblem != null) throw new IllegalArgumentException(lineProblem);
        String type = BankLineRules.normaliseType(req.transactionType());

        AccBankAccount bank = bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        if (!bank.isActive()) throw new IllegalStateException("This bank account is closed. Reopen it to add statement lines");
        String signedOff = BankReconRules.signedOffLineProblem(req.transactionDate(), bankRecRepo.signedOffThrough(tenantId, bankAccountId));
        if (signedOff != null) throw new HandyFlowException(signedOff, HttpStatus.CONFLICT, "BANK_SIGNED_OFF");

        BigDecimal provisional = bank.getCurrentBalance().add(BankLineRules.signed(type, req.amount()));
        AccBankTransaction tx = AccBankTransaction.create(tenantId, bankAccountId,
                req.transactionDate(), req.description(), req.reference(),
                req.amount(), type, provisional);
        bankTxRepo.save(tx);
        BigDecimal newBalance = restateBalances(tenantId, bank, provisional);
        bankAccountRepo.save(bank); // same @Transactional — both flush together, atomically
        log.info("Added {} tx bank={} amount={} newBalance={}", type, bankAccountId, req.amount(), newBalance);
        return toBankAccountResponse(bank);
    }

    /**
     * Puts the account's running balances in date order and sets the account's balance to the closing figure (opening
     * plus every line). {@code fallback} is used only when there is no database helper (a plain {@code new}).
     */
    private BigDecimal restateBalances(TenantId tenantId, AccBankAccount bank, BigDecimal fallback) {
        BigDecimal closing = fallback;
        if (bankBalances != null) {
            bankTxRepo.flush();
            closing = bankBalances.recompute(tenantId.getValue(), bank.getId(), bank.getOpeningBalance());
        }
        bank.updateBalance(closing);
        return closing;
    }

    /**
     * Deletes a statement line that should never have been there (for example a line imported into the wrong account).
     * Not allowed while the line is matched to a journal, nor in a signed-off period. The balances after it are put right,
     * and who deleted what is written to the audit trail.
     */
    @Transactional
    public BankAccountResponse deleteBankTransaction(TenantId tenantId, UUID bankAccountId, UUID transactionId, UUID userId) {
        AccBankAccount bank = bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        AccBankTransaction tx = bankTxRepo.findById(transactionId)
                .filter(t -> t.getBankAccountId().equals(bankAccountId))
                .orElseThrow(() -> new ResourceNotFoundException("BankTransaction", transactionId.toString()));
        boolean journalReversed = "REVERSED".equals(linkedJournalStatus(tenantId, tx));
        String problem = BankLineRules.deleteProblem(tx.isReconciled(), tx.getReconcileKind(), journalReversed,
                tx.getTransactionDate(), bankRecRepo.signedOffThrough(tenantId, bankAccountId));
        if (problem != null) throw new IllegalStateException(problem);

        Map<String, Object> before = new LinkedHashMap<>();
        before.put("bankAccountId", bankAccountId.toString());
        before.put("transactionDate", String.valueOf(tx.getTransactionDate()));
        before.put("description", tx.getDescription());
        before.put("reference", tx.getReference());
        before.put("amount", String.valueOf(tx.getAmount()));
        before.put("transactionType", tx.getTransactionType());
        before.put("deletedBy", String.valueOf(userId));

        bankTxRepo.delete(tx);
        BigDecimal newBalance = restateBalances(tenantId, bank,
                bank.getCurrentBalance().subtract(BankLineRules.signed(tx.getTransactionType(), tx.getAmount())));
        bankAccountRepo.save(bank);
        if (auditTrail != null) auditTrail.record(tenantId, "BANK_LINE_DELETED", "BANK_TRANSACTION", transactionId, before, null);
        log.info("Deleted bank transaction={} bank={} by={} newBalance={}", transactionId, bankAccountId, userId, newBalance);
        return toBankAccountResponse(bank);
    }

    @Transactional(readOnly = true)
    public Page<BankTransactionResponse> getBankTransactions(TenantId tenantId,
                                                             UUID bankAccountId, Pageable pageable) {
        bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        return bankTxRepo.findByBankAccount(tenantId, bankAccountId, pageable)
                .map(this::toBankTransactionResponse);
    }

    /** A bank account's statement lines with search and filters (audit finding 1.9). Newest first; the page size is capped. */
    @Transactional(readOnly = true)
    public Page<BankTransactionResponse> searchBankTransactions(TenantId tenantId, UUID bankAccountId, LocalDate from,
                                                                LocalDate to, String q, String reconciled, int page, int size) {
        bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        String dateProblem = ListFilterRules.dateProblem(from, to);
        if (dateProblem != null) throw new IllegalArgumentException(dateProblem);
        Boolean state = ListFilterRules.reconciledFilter(reconciled);
        Pageable pageable = PageRequest.of(ListFilterRules.pageIndex(page), ListFilterRules.pageSize(size),
                Sort.by(Sort.Direction.DESC, "transactionDate").and(Sort.by(Sort.Direction.DESC, "createdAt")));
        return bankTxRepo.findFiltered(tenantId, bankAccountId, ListFilterRules.fromOrMin(from), ListFilterRules.toOrMax(to),
                        ListFilterRules.likePattern(q), state == null, state != null && state, pageable)
                .map(this::toBankTransactionResponse);
    }

    // ── Bank statement import ────────────────────────────────────────────────

    private static final DateTimeFormatter ISO_DATE_FMT = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final DateTimeFormatter SA_DATE_FMT  = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /**
     * Generic 4-column CSV import: Date, Description, Reference, Amount
     * (header row expected, skipped automatically). Amount is signed —
     * positive = money in, negative = money out — translated into the
     * always-positive-amount + transactionType shape AccBankTransaction
     * actually stores. Duplicate rows (same account/date/amount/
     * description as something already imported) are skipped, not
     * errored, since re-uploading the same statement by mistake is a
     * realistic thing to happen.
     */
    @Transactional
    public ImportBankTransactionsResponse importBankTransactions(TenantId tenantId, UUID bankAccountId,
                                                                 ImportBankTransactionsRequest req) {
        AccBankAccount bank = bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        if (!bank.isActive()) throw new IllegalStateException("This bank account is closed. Reopen it to import a statement");

        String csv;
        try {
            csv = new String(Base64.getDecoder().decode(req.csvBase64()), java.nio.charset.StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Could not decode CSV file — expected base64");
        }

        String[] rawLines = csv.split("\r?\n");
        int imported = 0, skipped = 0, failed = 0;
        List<String> errors = new ArrayList<>();
        // Optional fifth column: the bank's own balance after the line. Checked against the books once all lines are in.
        Map<UUID, BigDecimal> statementBalances = new LinkedHashMap<>();
        Map<UUID, Integer> statementRows = new LinkedHashMap<>();
        List<String> warnings = new ArrayList<>();
        List<BankStatementRules.ChainRow> chain = new ArrayList<>();
        BigDecimal runningBalance = bank.getCurrentBalance(); // provisional: restated in date order after the loop
        LocalDate signedThrough = bankRecRepo.signedOffThrough(tenantId, bankAccountId);

        // Row 0 assumed to be a header — skipped unconditionally, matching
        // "Date,Description,Reference,Amount" as documented.
        for (int i = 1; i < rawLines.length; i++) {
            String raw = rawLines[i].trim();
            if (raw.isEmpty()) continue;

            List<String> cols = parseCsvLine(raw);
            if (cols.size() < 4) {
                failed++;
                errors.add("Row " + (i + 1) + ": expected 4 columns (Date, Description, Reference, Amount), got " + cols.size());
                continue;
            }

            try {
                LocalDate date = parseFlexibleDate(cols.get(0));
                String description = cols.get(1);
                String reference = cols.get(2);
                BigDecimal signedAmount = parseAmount(cols.get(3));

                String transactionType = signedAmount.compareTo(BigDecimal.ZERO) >= 0 ? "CREDIT" : "DEBIT";
                BigDecimal amount = signedAmount.abs();
                String amountProblem = BankLineRules.amountProblem(amount);
                if (amountProblem != null) throw new IllegalArgumentException(amountProblem);

                // Finance patch F12: a period that has been signed off takes no new lines.
                String signedOff = BankReconRules.signedOffLineProblem(date, signedThrough);
                if (signedOff != null) throw new IllegalStateException(signedOff);

                // The bank's own balance after this line, when the file has one. Read before the duplicate check so a skipped
                // line still counts in the chain: the statement's balances run straight through it.
                BigDecimal bankBalance = null;
                if (cols.size() > 4) {
                    BankStatementRules.Cell balance = BankStatementRules.parseBalance(cols.get(4));
                    if (balance.problem() != null) warnings.add("Row " + (i + 1) + ": " + balance.problem() + ", so it was not checked");
                    else if (balance.value() != null) {
                        bankBalance = balance.value();
                        chain.add(new BankStatementRules.ChainRow(i + 1, signedAmount, bankBalance));
                    }
                }

                if (bankTxRepo.existsDuplicate(tenantId, bankAccountId, date, amount, description)) {
                    skipped++;
                    continue;
                }

                runningBalance = "CREDIT".equals(transactionType)
                        ? runningBalance.add(amount)
                        : runningBalance.subtract(amount);

                AccBankTransaction tx = AccBankTransaction.create(tenantId, bankAccountId,
                        date, description, reference, amount, transactionType, runningBalance);
                tx.setBankBalance(bankBalance);
                bankTxRepo.save(tx);
                imported++;
                if (bankBalance != null) { statementBalances.put(tx.getId(), bankBalance); statementRows.put(tx.getId(), i + 1); }
            } catch (Exception e) {
                failed++;
                errors.add("Row " + (i + 1) + ": " + e.getMessage());
            }
        }

        // One pass for the whole file: every line, old and new, gets its balance in date order.
        runningBalance = restateBalances(tenantId, bank, runningBalance);
        bankAccountRepo.save(bank);

        // The statement's balance after a line must equal the books' balance after it. A difference means a line is missing,
        // doubled or wrong, or the opening balance is not the bank's: worth knowing now, not at month end.
        if (bankBalances != null && !statementBalances.isEmpty()) {
            Map<UUID, BigDecimal> books = bankBalances.balancesAfter(tenantId.getValue(), bankAccountId, statementBalances.keySet());
            List<String> differences = new ArrayList<>();
            statementBalances.forEach((id, statement) -> {
                String d = BankStatementRules.mismatch(statementRows.get(id), statement, books.get(id));
                if (d != null) differences.add(d);
            });
            warnings.addAll(BankStatementRules.listed(differences));
        }

        // Each balance in the file should follow from the one before it. Shown, never a reason to reject the file.
        warnings.addAll(BankStatementRules.listed(BankStatementRules.continuityBreaks(chain)));

        log.info("Imported {} bank transactions ({} skipped duplicates, {} failed) bankAccount={} newBalance={}",
                imported, skipped, failed, bankAccountId, runningBalance);

        return new ImportBankTransactionsResponse(imported, skipped, failed, errors, runningBalance, warnings);
    }

    // Basic quote-aware CSV split — handles "field, with a comma" but not
    // escaped ("") quotes within a quoted field. A full RFC4180 parser
    // felt like overkill for a generic 4-column importer; this covers the
    // realistic case (bank descriptions containing commas) without it.
    private List<String> parseCsvLine(String line) {
        List<String> result = new ArrayList<>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '"') {
                inQuotes = !inQuotes;
            } else if (c == ',' && !inQuotes) {
                result.add(field.toString().trim());
                field.setLength(0);
            } else {
                field.append(c);
            }
        }
        result.add(field.toString().trim());
        return result;
    }

    private LocalDate parseFlexibleDate(String s) {
        String trimmed = s.trim();
        try {
            return LocalDate.parse(trimmed, ISO_DATE_FMT);
        } catch (Exception e) {
            return LocalDate.parse(trimmed, SA_DATE_FMT); // dd/MM/yyyy — let this throw naturally if still bad
        }
    }

    // Defensive against "R 1234.56" / " 1234.56 " style pasted values —
    // does NOT handle thousands-separator commas, since comma is the CSV
    // delimiter itself; those need proper quoting in the source file.
    private BigDecimal parseAmount(String s) {
        String cleaned = s.trim().replace("R", "").replace(" ", "");
        return new BigDecimal(cleaned);
    }

    // ── Reconciliation ────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<MatchCandidateResponse> getMatchCandidates(TenantId tenantId, UUID bankAccountId, UUID transactionId) {
        AccBankAccount bank = bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        AccBankTransaction tx = bankTxRepo.findById(transactionId)
                .filter(t -> t.getBankAccountId().equals(bankAccountId))
                .orElseThrow(() -> new ResourceNotFoundException("BankTransaction", transactionId.toString()));

        if (bank.getAccountId() == null) {
            throw new IllegalStateException(
                    "This bank account has no linked Chart of Accounts entry — cannot suggest matches");
        }

        // +/- 30 days around the transaction date — a real bank statement
        // rarely lines up exactly with when a journal was actually entered.
        LocalDate from = tx.getTransactionDate().minusDays(30);
        LocalDate to   = tx.getTransactionDate().plusDays(30);
        List<AccJournalEntry> entries = journalRepo.findPostedInRange(tenantId, from, to);

        Set<UUID> alreadyLinked = new HashSet<>(bankTxRepo.findLinkedJournalLineIds(tenantId));

        // Money IN to the bank account is a DEBIT to that GL account
        // (increasing an asset); money OUT is a CREDIT — matching exactly
        // how AP's own postPaymentJournal() already credits a bank
        // account when a payment goes out.
        boolean wantDebitLine = "CREDIT".equals(tx.getTransactionType());

        List<MatchCandidateResponse> candidates = new ArrayList<>();
        for (AccJournalEntry entry : entries) {
            if (!"POSTED".equals(entry.getStatus())) continue;   // a reversed journal cannot be matched (audit 1.7)
            for (AccJournalLine line : entry.getLines()) {
                if (!bank.getAccountId().equals(line.getAccountId())) continue;
                if (alreadyLinked.contains(line.getId())) continue;

                BigDecimal lineAmount = wantDebitLine ? line.getDebitAmount() : line.getCreditAmount();
                if (lineAmount == null || lineAmount.compareTo(BigDecimal.ZERO) <= 0) continue;

                boolean exact = lineAmount.compareTo(tx.getAmount()) == 0
                        && entry.getEntryDate().equals(tx.getTransactionDate());

                candidates.add(new MatchCandidateResponse(line.getId(), entry.getId(), entry.getEntryNumber(),
                        entry.getEntryDate(), entry.getDescription(), lineAmount, exact));
            }
        }

        // Exact matches first, then closest amount, then closest date.
        candidates.sort((a, b) -> {
            if (a.exactMatch() != b.exactMatch()) return a.exactMatch() ? -1 : 1;
            int amountCmp = a.amount().subtract(tx.getAmount()).abs()
                    .compareTo(b.amount().subtract(tx.getAmount()).abs());
            if (amountCmp != 0) return amountCmp;
            long aDays = Math.abs(ChronoUnit.DAYS.between(a.entryDate(), tx.getTransactionDate()));
            long bDays = Math.abs(ChronoUnit.DAYS.between(b.entryDate(), tx.getTransactionDate()));
            return Long.compare(aDays, bDays);
        });

        return candidates;
    }

    @Transactional
    public BankTransactionResponse reconcileTransaction(TenantId tenantId, UUID bankAccountId,
                                                        UUID transactionId, ReconcileRequest req) {
        return reconcileTransaction(tenantId, bankAccountId, transactionId, req, null);
    }

    /** Finance patch F12: records who matched the line. */
    @Transactional
    public BankTransactionResponse reconcileTransaction(TenantId tenantId, UUID bankAccountId,
                                                        UUID transactionId, ReconcileRequest req, UUID userId) {
        AccBankAccount bank = bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        AccBankTransaction tx = bankTxRepo.findById(transactionId)
                .filter(t -> t.getBankAccountId().equals(bankAccountId))
                .orElseThrow(() -> new ResourceNotFoundException("BankTransaction", transactionId.toString()));

        if (tx.isReconciled())
            throw new IllegalStateException("This transaction is already reconciled");
        if (bankTxRepo.findLinkedJournalLineIds(tenantId).contains(req.journalLineId()))
            throw new IllegalStateException("That journal line is already linked to a different transaction");

        // Audit 1.7: the line must be this company's, posted, on this bank's ledger account, in the right direction, for the
        // same amount, and the period must not be signed off. Otherwise a wrong match hides a difference.
        BankMatchRules.Candidate chosen = journalRepo.findByLineId(tenantId, req.journalLineId())
                .map(e -> e.getLines().stream().filter(l -> req.journalLineId().equals(l.getId())).findFirst()
                        .map(l -> new BankMatchRules.Candidate(true, e.getStatus(), l.getAccountId(), l.getDebitAmount(), l.getCreditAmount()))
                        .orElse(BankMatchRules.Candidate.missing()))
                .orElse(BankMatchRules.Candidate.missing());
        String matchProblem = BankMatchRules.matchProblem(bank.getAccountId(), "CREDIT".equals(tx.getTransactionType()),
                tx.getAmount(), tx.getTransactionDate(), bankRecRepo.signedOffThrough(tenantId, bankAccountId), chosen);
        if (matchProblem != null) throw new IllegalStateException(matchProblem);

        tx.reconcile(req.journalLineId(), userId, "MATCHED", null);
        bankTxRepo.save(tx);
        log.info("Reconciled bank transaction={} to journalLine={}", transactionId, req.journalLineId());
        return toBankTransactionResponse(tx);
    }

    /**
     * Undoes a match to an existing journal line (audit 1.7), so a wrong match can be corrected. Not allowed once the
     * period is signed off, nor for a line matched by creating a journal (reverse that journal instead).
     */
    @Transactional
    public BankTransactionResponse unreconcileTransaction(TenantId tenantId, UUID bankAccountId, UUID transactionId, UUID userId) {
        bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        AccBankTransaction tx = bankTxRepo.findById(transactionId)
                .filter(t -> t.getBankAccountId().equals(bankAccountId))
                .orElseThrow(() -> new ResourceNotFoundException("BankTransaction", transactionId.toString()));
        String problem = BankMatchRules.unmatchProblem(tx.isReconciled(), tx.getReconcileKind(),
                "REVERSED".equals(linkedJournalStatus(tenantId, tx)), tx.getTransactionDate(),
                bankRecRepo.signedOffThrough(tenantId, bankAccountId));
        if (problem != null) throw new IllegalStateException(problem);
        tx.unreconcile();
        bankTxRepo.save(tx);
        log.info("Un-matched bank transaction={} by={}", transactionId, userId);
        return toBankTransactionResponse(tx);
    }

    /** The status of the journal a statement line is linked to, or null when it is not linked or cannot be found. */
    private String linkedJournalStatus(TenantId tenantId, AccBankTransaction tx) {
        if (tx.getJournalLineId() == null) return null;
        return journalRepo.findByLineId(tenantId, tx.getJournalLineId()).map(AccJournalEntry::getStatus).orElse(null);
    }

    /**
     * Undoes a line that was booked by creating a journal for it (audit 1.7 follow-up). Two presses, because the reversal is
     * drafted by one person and posted by another (finance patch F2): while the journal is posted this drafts its reversal;
     * once the reversal is posted, it removes the match so the line can be booked again or deleted.
     */
    @Transactional
    public UndoBookingResponse undoBooking(TenantId tenantId, UUID bankAccountId, UUID transactionId, UUID userId) {
        bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        AccBankTransaction tx = bankTxRepo.findById(transactionId)
                .filter(t -> t.getBankAccountId().equals(bankAccountId))
                .orElseThrow(() -> new ResourceNotFoundException("BankTransaction", transactionId.toString()));
        AccJournalEntry journal = tx.getJournalLineId() == null ? null
                : journalRepo.findByLineId(tenantId, tx.getJournalLineId()).orElse(null);
        BankMatchRules.Undo undo = BankMatchRules.undoBooking(tx.isReconciled(), tx.getReconcileKind(),
                journal == null ? null : journal.getStatus(), tx.getTransactionDate(), bankRecRepo.signedOffThrough(tenantId, bankAccountId));
        if (undo.problem() != null) throw new IllegalStateException(undo.problem());

        if (undo.step() == BankMatchRules.UndoStep.DRAFT_REVERSAL) {
            JournalEntryResponse draft = reverseJournalEntry(tenantId, journal.getId(), null, userId);
            log.info("Drafted reversal={} to undo the booking of bank transaction={}", draft.entryNumber(), transactionId);
            return new UndoBookingResponse("REVERSAL_DRAFTED",
                    "Reversal " + draft.entryNumber() + " is drafted. Once someone else posts it, press Undo booking again to free this line.",
                    draft.entryNumber(), toBankTransactionResponse(tx));
        }
        tx.unreconcile();
        bankTxRepo.save(tx);
        if (auditTrail != null) {
            Map<String, Object> after = new LinkedHashMap<>();
            after.put("journal", journal.getEntryNumber());
            after.put("undoneBy", String.valueOf(userId));
            auditTrail.record(tenantId, "BANK_BOOKING_UNDONE", "BANK_TRANSACTION", transactionId, null, after);
        }
        log.info("Un-matched bank transaction={} after its journal={} was reversed, by={}", transactionId, journal.getEntryNumber(), userId);
        return new UndoBookingResponse("UNMATCHED", "The line is free again: book it to the right account, or delete it.", null,
                toBankTransactionResponse(tx));
    }

    /**
     * For transactions with no existing journal to match against — the
     * common case for most real transactions on a first import. Creates
     * a brand-new two-line journal entry (bank's own GL account
     * automatically on the correct side per the transaction's direction,
     * otherAccountId as the other side) and links the bank line straight
     * to it. Same underlying createJournalEntry()/postJournalEntry() this
     * class already exposes — no separate posting logic reimplemented.
     */
    @Transactional
    public BankTransactionResponse reconcileWithNewJournal(TenantId tenantId, UUID bankAccountId,
                                                           UUID transactionId, ReconcileWithNewJournalRequest req) {
        return reconcileWithNewJournal(tenantId, bankAccountId, transactionId, req, null);
    }

    /**
     * Finance patch F2: records who made and posted the journal. It still posts at once: the amount, date and bank side
     * come from the imported bank statement, so the person chooses only the other account, and the bank line itself is the
     * evidence. Month-end review of these is covered by the reconciliation sign-off (plan step 12).
     */
    @Transactional
    public BankTransactionResponse reconcileWithNewJournal(TenantId tenantId, UUID bankAccountId,
                                                           UUID transactionId, ReconcileWithNewJournalRequest req,
                                                           UUID userId) {
        return reconcileWithNewJournal(tenantId, bankAccountId, transactionId, req, userId, null);
    }

    /** Finance patch F12: {@code ruleId} is the matching rule that chose the account, or null when a person chose it. */
    @Transactional
    public BankTransactionResponse reconcileWithNewJournal(TenantId tenantId, UUID bankAccountId,
                                                           UUID transactionId, ReconcileWithNewJournalRequest req,
                                                           UUID userId, UUID ruleId) {
        AccBankAccount bank = bankAccountRepo.findActiveById(tenantId, bankAccountId)
                .orElseThrow(() -> new ResourceNotFoundException("BankAccount", bankAccountId.toString()));
        AccBankTransaction tx = bankTxRepo.findById(transactionId)
                .filter(t -> t.getBankAccountId().equals(bankAccountId))
                .orElseThrow(() -> new ResourceNotFoundException("BankTransaction", transactionId.toString()));

        if (tx.isReconciled())
            throw new IllegalStateException("This transaction is already reconciled");
        if (bank.getAccountId() == null)
            throw new IllegalStateException(
                    "This bank account has no linked Chart of Accounts entry — cannot create a journal entry for it");

        boolean isMoneyIn = "CREDIT".equals(tx.getTransactionType());
        String description = req.description() != null ? req.description() : tx.getDescription();

        List<CreateJournalEntryRequest.JournalLineRequest> lines = isMoneyIn
                ? List.of(
                new CreateJournalEntryRequest.JournalLineRequest(bank.getAccountId(), description, tx.getAmount(), null),
                new CreateJournalEntryRequest.JournalLineRequest(req.otherAccountId(), description, null, tx.getAmount()))
                : List.of(
                new CreateJournalEntryRequest.JournalLineRequest(req.otherAccountId(), description, tx.getAmount(), null),
                new CreateJournalEntryRequest.JournalLineRequest(bank.getAccountId(), description, null, tx.getAmount()));

        // A journal booked from a statement line is typed BANK (audit section 2: it used to be MANUAL, so a tag rule on
        // journal type could not tell it from a journal a person keyed in). "BANK_RECONCILIATION" is not a valid type:
        // the allowed ones are in JournalInputRules.ENTRY_TYPES.
        CreateJournalEntryRequest createReq = new CreateJournalEntryRequest(
                tx.getTransactionDate(), description, tx.getReference(), "BANK", lines);

        JournalEntryResponse created = createJournalEntry(tenantId, createReq, userId);
        AccJournalEntry createdEntry = journalRepo.findActiveById(tenantId, created.id())
                .orElseThrow(() -> new ResourceNotFoundException("JournalEntry", created.id().toString()));
        JournalEntryResponse posted  = doPost(tenantId, createdEntry, userId);

        UUID bankLineId = posted.lines().stream()
                .filter(l -> bank.getAccountId().equals(l.accountId()))
                .findFirst()
                .map(JournalEntryResponse.JournalLineResponse::id)
                .orElseThrow(() -> new IllegalStateException(
                        "Could not find the bank account's line in the newly created journal entry"));

        tx.reconcile(bankLineId, userId, ruleId == null ? "NEW_JOURNAL" : "RULE", ruleId);
        bankTxRepo.save(tx);
        log.info("Reconciled bank transaction={} via new journal={}", transactionId, posted.entryNumber());
        return toBankTransactionResponse(tx);
    }

    // ── VAT ───────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<VatPeriodResponse> getVatPeriods(TenantId tenantId) {
        return vatPeriodRepo.findAll(tenantId).stream().map(this::toVatPeriodResponse).toList();
    }

    @Transactional
    public VatPeriodResponse createVatPeriod(TenantId tenantId,
                                             LocalDate periodStart, LocalDate periodEnd) {
        if (!periodEnd.isAfter(periodStart))
            throw new IllegalArgumentException("Period end must be after period start");
        vatPeriodRepo.findOpenPeriod(tenantId).ifPresent(p -> {
            throw new IllegalStateException(
                    "An open VAT period already exists: " + p.getPeriodStart() + " to " + p.getPeriodEnd());
        });
        AccVatPeriod period = AccVatPeriod.create(tenantId, periodStart, periodEnd);
        vatPeriodRepo.save(period);
        return toVatPeriodResponse(period);
    }

    // Closing, attaching and reopening a VAT period, and the VAT201 boxes, live in VatReturnService: a period is closed only
    // with a VAT201 attached that agrees with the ledger, and a closed period takes no journals dated inside it.

    /**
     * VAT201 figures from the ledger: output VAT is what the books owe (VAT Output 2100, credits less debits, so credit
     * notes reduce it and VAT posted by other modules counts); input VAT is the VAT asset account, debits less credits.
     * The invoice count and sales total come from the invoices issued in the period and are only a supporting schedule.
     */
    @Transactional(readOnly = true)
    public Vat201Response getVat201(TenantId tenantId, LocalDate from, LocalDate to) {
        InvoicingFacade.VatSummary vatSummary = invoicingFacade.getVatSummary(tenantId, from, to);

        List<VatReturnRules.Acct> accounts = accountRepo.findAllIncludingInactive(tenantId).stream()
                .map(a -> new VatReturnRules.Acct(a.getId(), a.getAccountCode(), a.getAccountType(), a.getAccountSubtype()))
                .toList();
        List<VatReturnRules.Line> lines = AggregateRules.vatLines(aggregates().sumsByAccount(tenantId.getValue(), from, to));
        VatReturnRules.Result vat = VatReturnRules.compute(accounts, lines);

        return new Vat201Response(from, to, vatSummary.invoiceCount(), vatSummary.totalSubtotal(), vat.outputVat(),
                vat.inputVat(), vat.netVatPayable());
    }

    // ── AR Aging ──────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public AgingReportResponse getArAging(TenantId tenantId) {
        List<InvoicingFacade.OutstandingInvoiceSummary> outstanding =
                invoicingFacade.findOutstandingInvoices(tenantId);
        LocalDate today = today(tenantId);

        BigDecimal current = BigDecimal.ZERO, days30 = BigDecimal.ZERO,
                days60 = BigDecimal.ZERO, days90 = BigDecimal.ZERO, over90 = BigDecimal.ZERO;
        List<AgingReportResponse.AgingLine> lines = new ArrayList<>();
        Map<UUID, String> customerNames = new HashMap<>();

        for (InvoicingFacade.OutstandingInvoiceSummary inv : outstanding) {
            BigDecimal balance = inv.total().subtract(inv.settled());   // finance patch F8: credit notes count
            if (balance.compareTo(BigDecimal.ZERO) <= 0) continue;

            LocalDate due = inv.dueDate() != null ? inv.dueDate() : today;
            long daysOverdue = ChronoUnit.DAYS.between(due, today);

            String bucket;
            if      (daysOverdue <= 0)  { bucket = "CURRENT"; current = current.add(balance); }
            else if (daysOverdue <= 30) { bucket = "1-30";    days30  = days30.add(balance);  }
            else if (daysOverdue <= 60) { bucket = "31-60";   days60  = days60.add(balance);  }
            else if (daysOverdue <= 90) { bucket = "61-90";   days90  = days90.add(balance);  }
            else                        { bucket = "90+";     over90  = over90.add(balance);  }

            // One CRM lookup per customer, not per invoice: a customer with many open invoices is looked up once.
            String customerName = inv.customerId() != null
                    ? customerNames.computeIfAbsent(inv.customerId(), id -> crmFacade.findCustomerById(tenantId, id)
                            .map(c -> c.name())
                            .orElse("Customer " + id.toString().substring(0, 8)))
                    : inv.walkinClientName();
            lines.add(new AgingReportResponse.AgingLine(
                    inv.id(), inv.invoiceNumber(),
                    customerName,
                    inv.dueDate(), daysOverdue > 0 ? (int) daysOverdue : 0,
                    balance, bucket));
        }

        lines.sort(Comparator.comparingLong(AgingReportResponse.AgingLine::daysOverdue).reversed());
        BigDecimal total = current.add(days30).add(days60).add(days90).add(over90);
        return new AgingReportResponse(today, lines, current, days30, days60, days90, over90, total);
    }

    // ── Financial Reports ─────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public FinancialReportResponse getProfitAndLoss(TenantId tenantId,
                                                    LocalDate from, LocalDate to) {
        coaSeeder.seedForTenant(tenantId);
        Map<UUID, AccAccount> accounts = accountRepo.findAllIncludingInactive(tenantId)
                .stream().collect(Collectors.toMap(AccAccount::getId, a -> a));
        Map<UUID, BigDecimal> openings = new HashMap<>();
        accounts.values().forEach(a -> openings.put(a.getId(), a.getOpeningBalance()));
        Map<UUID, BigDecimal> balances = AggregateRules.balances(openings,
                aggregates().sumsByAccount(tenantId.getValue(), from, to));

        var incomeLines  = buildLines(accounts, balances, "INCOME",  true);
        var expenseLines = buildLines(accounts, balances, "EXPENSE", false);
        BigDecimal totalIncome  = sum(incomeLines);
        BigDecimal totalExpense = sum(expenseLines);

        return new FinancialReportResponse("PROFIT_AND_LOSS", from, to,
                List.of(new FinancialReportResponse.ReportSection("Income",   incomeLines,  totalIncome),
                        new FinancialReportResponse.ReportSection("Expenses", expenseLines, totalExpense)),
                totalIncome.subtract(totalExpense));
    }

    /**
     * The Profit & Loss for a period beside the same report for an earlier one: the period before it, or the same dates a
     * year earlier ({@link ReportPeriodRules}). Both are the ordinary P&L, so they agree with the single report.
     */
    @Transactional(readOnly = true)
    public ComparativeReportResponse getProfitAndLossComparative(TenantId tenantId, LocalDate from, LocalDate to, String compare) {
        String problem = ReportPeriodRules.comparisonProblem(from, to, compare);
        if (problem != null) throw new IllegalArgumentException(problem);
        LocalDate[] before = ReportPeriodRules.previous(from, to, compare);
        return new ComparativeReportResponse(compare, getProfitAndLoss(tenantId, from, to), getProfitAndLoss(tenantId, before[0], before[1]));
    }

    /**
     * Trial balance as at {@code to}. Balance-sheet accounts are cumulative; income and expense cover {@code from}
     * (the start of the financial year) to {@code to}, with earlier years rolled into Retained Earnings.
     */
    @Transactional(readOnly = true)
    public FinancialReportResponse getTrialBalance(TenantId tenantId,
                                                   LocalDate from, LocalDate to) {
        coaSeeder.seedForTenant(tenantId);
        from = financialYearStart(tenantId, from, to);
        PositionReportRules.Position position = position(tenantId, from, to);

        List<FinancialReportResponse.ReportLine> lines = new ArrayList<>();
        BigDecimal totalDebits = BigDecimal.ZERO, totalCredits = BigDecimal.ZERO;
        for (PositionReportRules.Row row : PositionReportRules.trialBalance(position)) {
            lines.add(new FinancialReportResponse.ReportLine(
                    row.code(), row.name(), row.net(), row.debit(), row.credit()));
            totalDebits  = totalDebits.add(row.debit());
            totalCredits = totalCredits.add(row.credit());
        }

        return new FinancialReportResponse("TRIAL_BALANCE", from, to,
                List.of(new FinancialReportResponse.ReportSection("All Accounts", lines, totalDebits)),
                totalDebits.subtract(totalCredits));
    }

    /**
     * Balance sheet as at {@code to}: every posted journal up to that date. {@code from} is the start of the financial
     * year: profit before it is Retained Earnings (3020), profit from it is Current Year Earnings (3040).
     */
    @Transactional(readOnly = true)
    public FinancialReportResponse getBalanceSheet(TenantId tenantId, LocalDate from, LocalDate to) {
        coaSeeder.seedForTenant(tenantId);
        from = financialYearStart(tenantId, from, to);
        PositionReportRules.Sheet sheet = PositionReportRules.balanceSheet(position(tenantId, from, to));

        return new FinancialReportResponse("BALANCE_SHEET", from, to,
                List.of(new FinancialReportResponse.ReportSection("Assets",      reportLines(sheet.assets()),      sheet.totalAssets()),
                        new FinancialReportResponse.ReportSection("Liabilities", reportLines(sheet.liabilities()), sheet.totalLiabilities()),
                        new FinancialReportResponse.ReportSection("Equity",      reportLines(sheet.equity()),      sheet.totalEquity())),
                sheet.totalLiabilities().add(sheet.totalEquity()));
    }

    private PositionReportRules.Position position(TenantId tenantId, LocalDate from, LocalDate to) {
        List<PositionReportRules.Acct> accounts = accountRepo.findAllIncludingInactive(tenantId).stream()
                .map(a -> new PositionReportRules.Acct(a.getId(), a.getAccountCode(), a.getAccountName(),
                        a.getAccountType(), a.getOpeningBalance()))
                .toList();
        List<PositionReportRules.Move> moves = AggregateRules.positionMoves(
                aggregates().positionGroups(tenantId.getValue(), from, to), from);
        return PositionReportRules.compute(accounts, moves, from, to);
    }

    private List<FinancialReportResponse.ReportLine> reportLines(List<PositionReportRules.Line> lines) {
        return lines.stream()
                .map(l -> new FinancialReportResponse.ReportLine(l.code(), l.name(), l.amount()))
                .toList();
    }

    /**
     * Drill down from any report line (P&L, Balance Sheet, or Trial
     * Balance — all three work identically here) into the actual POSTED
     * journal lines that fed its displayed amount. Deliberately the same
     * source query (findPostedInRange, filtered to this account) every
     * report method already uses — this isn't a separate reimplementation
     * that could drift out of sync with what the reports themselves show.
     */
    @Transactional(readOnly = true)
    public AccountDrillDownResponse getAccountDrillDown(TenantId tenantId, String accountCode,
                                                        LocalDate from, LocalDate to) {
        AccAccount account = accountRepo.findByTenantAndCode(tenantId, accountCode)
                .orElseThrow(() -> new ResourceNotFoundException("Account", accountCode));

        // Income and expense lines are those of the period; balance-sheet accounts carry everything up to the date,
        // which is what the Balance Sheet and Trial Balance show for them.
        boolean periodOnly = "INCOME".equals(account.getAccountType()) || "EXPENSE".equals(account.getAccountType());
        List<AccountDrillDownResponse.DrillDownLine> lines = aggregates().accountLines(
                tenantId.getValue(), account.getId(), periodOnly ? from : null, to);
        BigDecimal totalDebit = BigDecimal.ZERO, totalCredit = BigDecimal.ZERO;
        for (AccountDrillDownResponse.DrillDownLine l : lines) {
            totalDebit  = totalDebit.add(l.debitAmount());
            totalCredit = totalCredit.add(l.creditAmount());
        }

        return new AccountDrillDownResponse(account.getAccountCode(), account.getAccountName(),
                account.getOpeningBalance(), lines, totalDebit, totalCredit,
                totalDebit.subtract(totalCredit));
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private List<FinancialReportResponse.ReportLine> buildLines(
            Map<UUID, AccAccount> accounts, Map<UUID, BigDecimal> balances,
            String type, boolean positiveIsCredit) {
        return accounts.values().stream()
                .filter(a -> type.equals(a.getAccountType()))
                .map(a -> {
                    BigDecimal bal = balances.getOrDefault(a.getId(), BigDecimal.ZERO);
                    BigDecimal displayed = positiveIsCredit ? bal.negate() : bal;
                    return new FinancialReportResponse.ReportLine(
                            a.getAccountCode(), a.getAccountName(), displayed);
                })
                .filter(l -> l.amount().compareTo(BigDecimal.ZERO) != 0)
                .sorted(Comparator.comparing(FinancialReportResponse.ReportLine::accountCode))
                .toList();
    }

    private BigDecimal sum(List<FinancialReportResponse.ReportLine> lines) {
        return lines.stream().map(FinancialReportResponse.ReportLine::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private AccountResponse toAccountResponse(AccAccount a) {
        return new AccountResponse(a.getId(), a.getAccountCode(), a.getAccountName(),
                a.getAccountType(), a.getAccountSubtype(), a.isSystem(),
                a.getOpeningBalance(), a.getDescription());
    }

    private JournalEntryResponse toJournalResponse(AccJournalEntry e,
                                                   Map<UUID, AccAccount> accountMap) {
        List<JournalEntryResponse.JournalLineResponse> lines = e.getLines().stream()
                .map(l -> {
                    AccAccount acc = accountMap.get(l.getAccountId());
                    return new JournalEntryResponse.JournalLineResponse(
                            l.getId(), l.getAccountId(),
                            acc != null ? acc.getAccountCode() : null,
                            acc != null ? acc.getAccountName() : null,
                            l.getDescription(), l.getDebitAmount(), l.getCreditAmount(), l.getCostCentreId());
                }).toList();
        return new JournalEntryResponse(e.getId(), e.getEntryNumber(), e.getEntryDate(),
                e.getDescription(), e.getReference(), e.getEntryType(), e.getStatus(),
                e.getTotalDebit(), e.getTotalCredit(), e.isBalanced(), lines,
                e.getCreatedBy(), e.getCreatedAt(), e.getPostedBy(), e.getPostedAt(), e.getReversesEntryId());
    }

    private BankAccountResponse toBankAccountResponse(AccBankAccount b) {
        return new BankAccountResponse(b.getId(), b.getBankName(), b.getAccountName(),
                b.getAccountNumber(), b.getBranchCode(), b.getAccountType(),
                b.getCurrency(), b.getCurrentBalance(), b.isActive(), b.getAccountId(),
                b.getLowBalanceThreshold());
    }

    private BankTransactionResponse toBankTransactionResponse(AccBankTransaction t) {
        return new BankTransactionResponse(t.getId(), t.getBankAccountId(),
                t.getTransactionDate(), t.getDescription(), t.getReference(),
                t.getAmount(), t.getTransactionType(), t.getBalanceAfter(),
                t.isReconciled(), t.getCreatedAt(),
                t.getJournalLineId(), t.getReconciledAt(), t.getReconcileKind());
    }

    private VatPeriodResponse toVatPeriodResponse(AccVatPeriod v) {
        return new VatPeriodResponse(v.getId(), v.getPeriodStart(), v.getPeriodEnd(),
                v.getStatus(), v.getOutputVat(), v.getInputVat(), v.getVatPayable(), v.getVat201AttachedAt(), v.getClosedAt());
    }

    // ── Monthly summary for dashboard charts ──────────────────────────────────

    @Transactional(readOnly = true)
    public List<MonthlySummaryResponse> getMonthlySummary(TenantId tenantId, int months) {
        String monthsProblem = ReportPeriodRules.summaryMonthsProblem(months);
        if (monthsProblem != null) throw new IllegalArgumentException(monthsProblem);
        List<MonthlySummaryResponse> result = new ArrayList<>();
        YearMonth current = YearMonth.from(today(tenantId));
        if (months <= 0) return result;

        // One query for the whole window instead of one per month, and the chart of accounts read once.
        Map<UUID, String> typeById = new HashMap<>();
        accountRepo.findAllIncludingInactive(tenantId).forEach(a -> typeById.put(a.getId(), a.getAccountType()));
        Map<YearMonth, Map<UUID, AggregateRules.Sums>> byMonth = aggregates().monthly(tenantId.getValue(),
                current.minusMonths(months - 1L).atDay(1), current.atEndOfMonth());

        for (int i = months - 1; i >= 0; i--) {
            YearMonth ym = current.minusMonths(i);
            var figures = AggregateRules.revenueAndExpenses(byMonth.getOrDefault(ym, Map.of()), typeById);
            result.add(new MonthlySummaryResponse(
                    ym.getYear(), ym.getMonthValue(),
                    ym.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH),
                    figures.revenue(),
                    figures.expenses(),
                    figures.revenue().subtract(figures.expenses())
            ));
        }
        return result;
    }

    // ── Email notifications ───────────────────────────────────────────────────

    /**
     * Send VAT period closing reminder.
     * Called by AccountingNotificationScheduler when a period closes within 7 days.
     * pdfBytes is nullable — the scheduler generates it separately (this
     * class can't inject AccountingReportPdfService itself, since that
     * service already injects AccountingService — would be circular) and
     * passes null if PDF generation failed, so a reminder still goes out
     * even without the attachment rather than not sending at all.
     */
    public void sendVatReminder(TenantId tenantId, String recipientEmail,
                                String companyName, LocalDate periodEnd, BigDecimal estimatedVat,
                                byte[] pdfBytes) {
        String subject = "VAT Period Closing Soon — " + periodEnd.format(
                DateTimeFormatter.ofPattern("d MMM yyyy"));
        String body = vatReminderEmail(companyName, periodEnd, estimatedVat);
        if (pdfBytes != null) {
            emailService.sendWithAttachment(recipientEmail, subject, body, "VAT201-summary.pdf", pdfBytes);
        } else {
            emailService.send(recipientEmail, subject, body);
        }
        log.info("Sent VAT reminder to={} periodEnd={} withPdf={}", recipientEmail, periodEnd, pdfBytes != null);
    }

    /**
     * Send overdue AR alert.
     * Called by AccountingNotificationScheduler daily for outstanding invoices > 30 days.
     * Same nullable-pdfBytes reasoning as sendVatReminder() above.
     */
    public void sendOverdueArAlert(TenantId tenantId, String recipientEmail,
                                   String companyName, AgingReportResponse aging,
                                   byte[] pdfBytes) {
        long overdueCount = aging.lines().stream()
                .filter(l -> !"CURRENT".equals(l.bucket())).count();
        if (overdueCount == 0) return;  // nothing overdue, skip

        BigDecimal overdueTotal = aging.days1to30()
                .add(aging.days31to60()).add(aging.days61to90()).add(aging.over90());

        String subject = String.format("Overdue Invoices Alert — %d invoice%s, %s outstanding",
                overdueCount, overdueCount == 1 ? "" : "s", fmtAmount(overdueTotal));
        String body = overdueArEmail(companyName, aging, overdueCount, overdueTotal);
        if (pdfBytes != null) {
            emailService.sendWithAttachment(recipientEmail, subject, body, "AR-aging-report.pdf", pdfBytes);
        } else {
            emailService.send(recipientEmail, subject, body);
        }
        log.info("Sent overdue AR alert to={} overdueCount={} total={} withPdf={}",
                recipientEmail, overdueCount, overdueTotal, pdfBytes != null);
    }

    private String fmtAmount(BigDecimal v) {
        return "R " + String.format("%,.2f", v);
    }

    // ── Email templates ───────────────────────────────────────────────────────

    String vatReminderEmail(String company, LocalDate periodEnd, BigDecimal estimatedVat) {
        return """
            <!DOCTYPE html>
            <html><body style="font-family:Arial,sans-serif;color:#0F172A;max-width:600px;margin:0 auto;padding:20px">
              <div style="background:#7C3AED;padding:24px;border-radius:8px 8px 0 0">
                <h1 style="color:white;margin:0;font-size:20px">VAT Return Reminder</h1>
                <p style="color:#DDD6FE;margin:6px 0 0;font-size:13px">%s</p>
              </div>
              <div style="background:#F5F3FF;padding:24px;border-radius:0 0 8px 8px">
                <p style="font-size:15px">Your VAT period closes on <strong>%s</strong>.</p>
                <div style="background:white;border-radius:8px;padding:16px;margin:16px 0">
                  <div style="font-size:11px;color:#7C3AED;font-weight:700;letter-spacing:0.05em;margin-bottom:4px">ESTIMATED VAT PAYABLE</div>
                  <div style="font-size:28px;font-weight:800;color:#DC2626">%s</div>
                  <div style="font-size:12px;color:#64748B;margin-top:4px">Based on posted journal entries</div>
                </div>
                <p style="font-size:13px;color:#64748B">Log in to HandyFlow to review your VAT201 and close the period before the due date.</p>
              </div>
            </body></html>
            """.formatted(org.springframework.web.util.HtmlUtils.htmlEscape(company),
                periodEnd.format(DateTimeFormatter.ofPattern("d MMMM yyyy")),
                fmtAmount(estimatedVat));
    }

    String overdueArEmail(String company, AgingReportResponse aging,
                                  long overdueCount, BigDecimal overdueTotal) {
        StringBuilder rows = new StringBuilder();
        aging.lines().stream()
                .filter(l -> !"CURRENT".equals(l.bucket()))
                .limit(10)
                .forEach(l -> rows.append(String.format(
                        "<tr><td style='padding:8px;border-bottom:1px solid #F1F5F9'>%s</td>"
                                + "<td style='padding:8px;border-bottom:1px solid #F1F5F9'>%s</td>"
                                + "<td style='padding:8px;border-bottom:1px solid #F1F5F9;text-align:right;color:#DC2626;font-weight:600'>%s</td>"
                                + "<td style='padding:8px;border-bottom:1px solid #F1F5F9;text-align:center'>"
                                + "<span style='background:#FEF2F2;color:#DC2626;padding:2px 8px;border-radius:10px;font-size:11px;font-weight:700'>%s</span></td></tr>",
                        l.invoiceNumber(),
                        org.springframework.web.util.HtmlUtils.htmlEscape(l.customerName()),
                        fmtAmount(l.balance()), l.bucket())));

        return """
            <!DOCTYPE html>
            <html><body style="font-family:Arial,sans-serif;color:#0F172A;max-width:600px;margin:0 auto;padding:20px">
              <div style="background:#DC2626;padding:24px;border-radius:8px 8px 0 0">
                <h1 style="color:white;margin:0;font-size:20px">Overdue Invoices Alert</h1>
                <p style="color:#FEE2E2;margin:6px 0 0;font-size:13px">%s</p>
              </div>
              <div style="background:#FEF2F2;padding:24px;border-radius:0 0 8px 8px">
                <p style="font-size:15px">You have <strong>%d overdue invoice%s</strong> totalling <strong style="color:#DC2626">%s</strong>.</p>
                <table style="width:100%%;border-collapse:collapse;background:white;border-radius:8px;overflow:hidden;margin:16px 0">
                  <thead>
                    <tr style="background:#0F172A">
                      <th style="padding:10px;color:white;font-size:11px;text-align:left">Invoice</th>
                      <th style="padding:10px;color:white;font-size:11px;text-align:left">Customer</th>
                      <th style="padding:10px;color:white;font-size:11px;text-align:right">Balance</th>
                      <th style="padding:10px;color:white;font-size:11px;text-align:center">Age</th>
                    </tr>
                  </thead>
                  <tbody>%s</tbody>
                </table>
                <p style="font-size:13px;color:#64748B">Log in to HandyFlow to view the full AR Aging report and follow up with customers.</p>
              </div>
            </body></html>
            """.formatted(org.springframework.web.util.HtmlUtils.htmlEscape(company),
                overdueCount, overdueCount == 1 ? "" : "s",
                fmtAmount(overdueTotal), rows);
    }

    /**
     * Called daily by AccountingNotificationScheduler for every tenant
     * with at least one bank account below its own threshold. Fires
     * every day the condition persists, not just once — matching the
     * confirmed pattern NoShowAlertScheduler already uses for an
     * unresolved shift, since a persistently low balance is the same
     * kind of ongoing problem, not a one-off heads-up.
     */
    public void sendLowBalanceAlert(TenantId tenantId, String recipientEmail,
                                    String companyName, List<AccBankAccount> lowAccounts) {
        String subject = String.format("Low Bank Balance — %d account%s below threshold",
                lowAccounts.size(), lowAccounts.size() == 1 ? "" : "s");
        String body = lowBalanceEmail(companyName, lowAccounts);
        emailService.send(recipientEmail, subject, body);
        log.info("Sent low balance alert to={} accountCount={}", recipientEmail, lowAccounts.size());
    }

    /**
     * Called daily by AccountingNotificationScheduler for every OPEN VAT
     * period past its own end date. Same daily-repeat-until-resolved
     * reasoning as sendLowBalanceAlert() above — an overdue VAT period is
     * an active compliance risk, not a one-time reminder that should go
     * quiet while the actual problem is still unresolved.
     */
    public void sendVatOverdueEscalation(TenantId tenantId, String recipientEmail,
                                         String companyName, LocalDate periodEnd, long daysOverdue) {
        String subject = String.format("VAT Period Overdue — %d day%s past due",
                daysOverdue, daysOverdue == 1 ? "" : "s");
        String body = vatOverdueEmail(companyName, periodEnd, daysOverdue);
        emailService.send(recipientEmail, subject, body);
        log.info("Sent VAT overdue escalation to={} periodEnd={} daysOverdue={}",
                recipientEmail, periodEnd, daysOverdue);
    }

    String lowBalanceEmail(String company, List<AccBankAccount> lowAccounts) {
        StringBuilder rows = new StringBuilder();
        for (AccBankAccount b : lowAccounts) {
            rows.append(String.format(
                    "<tr><td style='padding:8px;border-bottom:1px solid #F1F5F9'>%s — %s</td>"
                            + "<td style='padding:8px;border-bottom:1px solid #F1F5F9;text-align:right;color:#DC2626;font-weight:600'>%s</td>"
                            + "<td style='padding:8px;border-bottom:1px solid #F1F5F9;text-align:right;color:#64748B'>%s</td></tr>",
                    org.springframework.web.util.HtmlUtils.htmlEscape(b.getBankName()),
                    org.springframework.web.util.HtmlUtils.htmlEscape(b.getAccountName()),
                    fmtAmount(b.getCurrentBalance()), fmtAmount(b.getLowBalanceThreshold())));
        }

        return """
            <!DOCTYPE html>
            <html><body style="font-family:Arial,sans-serif;color:#0F172A;max-width:600px;margin:0 auto;padding:20px">
              <div style="background:#DC2626;padding:24px;border-radius:8px 8px 0 0">
                <h1 style="color:white;margin:0;font-size:20px">Low Bank Balance Alert</h1>
                <p style="color:#FEE2E2;margin:6px 0 0;font-size:13px">%s</p>
              </div>
              <div style="background:#FEF2F2;padding:24px;border-radius:0 0 8px 8px">
                <p style="font-size:15px">The following account%s below the threshold you set:</p>
                <table style="width:100%%;border-collapse:collapse;background:white;border-radius:8px;overflow:hidden;margin:16px 0">
                  <thead>
                    <tr style="background:#0F172A">
                      <th style="padding:10px;color:white;font-size:11px;text-align:left">Account</th>
                      <th style="padding:10px;color:white;font-size:11px;text-align:right">Current Balance</th>
                      <th style="padding:10px;color:white;font-size:11px;text-align:right">Threshold</th>
                    </tr>
                  </thead>
                  <tbody>%s</tbody>
                </table>
                <p style="font-size:13px;color:#64748B">This will keep sending daily until the balance is back above the threshold, or you change/clear the threshold on that account.</p>
              </div>
            </body></html>
            """.formatted(org.springframework.web.util.HtmlUtils.htmlEscape(company),
                lowAccounts.size() == 1 ? " is" : "s are", rows);
    }

    String vatOverdueEmail(String company, LocalDate periodEnd, long daysOverdue) {
        return """
            <!DOCTYPE html>
            <html><body style="font-family:Arial,sans-serif;color:#0F172A;max-width:600px;margin:0 auto;padding:20px">
              <div style="background:#7F1D1D;padding:24px;border-radius:8px 8px 0 0">
                <h1 style="color:white;margin:0;font-size:20px">⚠ VAT Period Overdue</h1>
                <p style="color:#FECACA;margin:6px 0 0;font-size:13px">%s</p>
              </div>
              <div style="background:#FEF2F2;padding:24px;border-radius:0 0 8px 8px">
                <p style="font-size:15px">Your VAT period that ended <strong>%s</strong> is still open —
                  <strong style="color:#7F1D1D">%d day%s overdue</strong>.</p>
                <p style="font-size:13px;color:#64748B">Missing a SARS VAT201 deadline can carry real penalties. Log in to HandyFlow, review and close this period, and submit as soon as possible. This reminder will repeat daily until the period is closed.</p>
              </div>
            </body></html>
            """.formatted(org.springframework.web.util.HtmlUtils.htmlEscape(company),
                periodEnd.format(DateTimeFormatter.ofPattern("d MMMM yyyy")),
                daysOverdue, daysOverdue == 1 ? "" : "s");
    }

}