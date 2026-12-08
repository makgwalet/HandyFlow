package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accountant.domain.model.*;
import za.co.handyflow.platform.accountant.domain.repository.*;
import za.co.handyflow.platform.accountant.dto.*;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.accountant.application.internal.documents.AccountantDocumentService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountantService {

    private final AccClientRepository      clientRepo;
    private final TaxDeadlineRepository    deadlineRepo;
    private final AccJournalRepository     journalRepo;
    private final TimeEntryRepository      timeEntryRepo;
    private final FeeNoteRepository        feeNoteRepo;
    private final DeadlineEngine           deadlineEngine;
    private final FeeNoteNumberGenerator   feeNoteNumberGen;
    private final TaxDocumentService       taxDocuments;
    private final AccountantMailer         mailer;
    private final FicaDocumentAudit        ficaAudit;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final AccountantProfileRepository profileRepo;
    private final EmailService             emailService;
    private final AccPaymentReceivedRepository paymentRepo;
    private final AccountantDocumentService documents;
    private final AccFicaDocumentRepository ficaDocRepo;
    private final AccPeriodRepository       periodRepo;
    private final AccCoaAccountRepository   coaAccountRepo;
    private final AccJournalLineRepository  journalLineRepo;
    private final AccPortalAccessGrantRepository portalGrantRepo;
    // Finance patch F15: client-level access, auto-assignment of a new client's creator, and signed-off years.
    private final ClientAccessService       clientAccess;
    private final ClientAssignmentService   clientAssignments;
    private final EngagementService         engagements;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    private final AccountantPostingService posting;
    // FIX (VAT sweep, module 2): replaces a hardcoded
    // subtotal.multiply(new BigDecimal("0.15")) fallback below.
    private final VatRateProvider vatRateProvider;


    // ── L2: Client portfolio ──────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<ClientResponse> getClients(TenantId tenantId, Pageable pageable) {
        return getClients(tenantId, pageable, null);
    }

    /** {@code search} narrows by name, registered name, registration, tax or VAT number (what a picker types). */
    @Transactional(readOnly = true)
    public Page<ClientResponse> getClients(TenantId tenantId, Pageable pageable, String search) {
        String like = ClientSearchRules.likePattern(search);
        if (clientAccess.seesAll()) {
            return (like == null ? clientRepo.findAllActive(tenantId, pageable) : clientRepo.searchActive(tenantId, like, pageable))
                    .map(c -> toClientResponse(c, tenantId));
        }
        // Finance patch F15: staff without ACCOUNTANT_ALL_CLIENTS see only the clients they are assigned to.
        List<AccClient> mine = clientAccess.visible(tenantId,
                (like == null ? clientRepo.findAllActive(tenantId, Pageable.unpaged()) : clientRepo.searchActive(tenantId, like, Pageable.unpaged())).getContent(),
                AccClient::getId);
        int from = (int) Math.min(pageable.getOffset(), mine.size());
        int to = (int) Math.min(from + (long) pageable.getPageSize(), mine.size());
        return new org.springframework.data.domain.PageImpl<>(
                mine.subList(from, to).stream().map(c -> toClientResponse(c, tenantId)).toList(), pageable, mine.size());
    }

    @Transactional(readOnly = true)
    public ClientResponse getClient(TenantId tenantId, UUID clientId) {
        return clientRepo.findActiveById(tenantId, clientId)
                .map(c -> toClientResponse(c, tenantId))
                .orElseThrow(() -> new ResourceNotFoundException("Client", clientId.toString()));
    }

    @Transactional
    public ClientResponse createClient(TenantId tenantId, CreateClientRequest req) {
        return createClient(tenantId, req, null);
    }

    /** Finance patch F15: the person who registers a client is assigned to it as preparer. */
    @Transactional
    public ClientResponse createClient(TenantId tenantId, CreateClientRequest req, UUID createdBy) {
        AccClient client = AccClient.create(tenantId, req.entityType(), req.tradingName(),
                req.registeredName(), req.registrationNumber(), req.taxReferenceNumber(),
                req.vatNumber(), req.vatCategory(), req.yearEndMonth(),
                req.contactEmail(), req.contactPhone());
        client.updateAddress(req.addressStreet(), req.addressSuburb(), req.addressCity(),
                req.addressProvince(), req.addressPostalCode());
        clientRepo.save(client);
        clientAssignments.assignCreator(tenantId, client.getId(), createdBy);
        log.info("Created acc_client={} entity={} tenant={}", client.getTradingName(), client.getEntityType(), tenantId);

        if (req.sendWelcomeEmail()) {
            if (client.getContactEmail() != null && !client.getContactEmail().isBlank()) {
                String firmName = mailer.firmName(tenantId);
                mailer.send(tenantId, client.getContactEmail(), "Welcome to " + firmName,
                        ClientEmailContent.welcome(client.getTradingName(), firmName), List.of());
            } else {
                log.warn("sendWelcomeEmail=true for client={} but no contact email on file — no email sent",
                        client.getId());
            }
        }

        return toClientResponse(client, tenantId);
    }

    @Transactional
    public ClientResponse updateClient(TenantId tenantId, UUID clientId, UpdateClientRequest req) {
        AccClient client = findActive(tenantId, clientId);
        ClientEditRules.validate(req);

        String oldCat = client.getVatCategory();
        Integer oldYe = client.getYearEndMonth();
        boolean oldPaye = client.isPayeRegistered(), oldProv = client.isProvisionalTaxpayer();
        String newVatNumber = req.vatNumber() != null ? req.vatNumber().replaceAll("[\\s-]", "") : client.getVatNumber();
        String newCat = req.vatCategory() != null ? req.vatCategory() : client.getVatCategory();
        ClientEditRules.checkVatPair(newVatNumber, newCat);

        client.updateDetails(req.tradingName(), req.registeredName(), req.registrationNumber(),
                req.taxReferenceNumber() == null ? null : req.taxReferenceNumber().replaceAll("[\\s-]", ""),
                req.vatNumber() == null ? null : newVatNumber,
                req.vatCategory(), req.yearEndMonth(), req.contactEmail(), req.contactPhone());
        client.updateRegistrations(req.payeRegistered(), req.provisionalTaxpayer());
        if (req.riskRating() != null) client.updateRisk(req.riskRating().trim().toUpperCase());
        if (req.addressStreet() != null || req.addressSuburb() != null || req.addressCity() != null
                || req.addressProvince() != null || req.addressPostalCode() != null) {
            client.updateAddress(
                    req.addressStreet() != null ? req.addressStreet() : client.getAddressStreet(),
                    req.addressSuburb() != null ? req.addressSuburb() : client.getAddressSuburb(),
                    req.addressCity() != null ? req.addressCity() : client.getAddressCity(),
                    req.addressProvince() != null ? req.addressProvince() : client.getAddressProvince(),
                    req.addressPostalCode() != null ? req.addressPostalCode() : client.getAddressPostalCode());
        }
        clientRepo.save(client);
        log.info("Updated acc_client={} tenant={} by={}", clientId, tenantId, TenantContext.getCurrentUserId());

        // A new VAT category or year-end changes the SARS calendar: rebuild the dates still ahead.
        if (ClientEditRules.affectsDeadlines(oldCat, client.getVatCategory(), oldYe, client.getYearEndMonth())
                || oldPaye != client.isPayeRegistered() || oldProv != client.isProvisionalTaxpayer()) {
            int year = java.time.LocalDate.now().getYear();
            generateDeadlines(tenantId, clientId, year);
        }
        return toClientResponse(client, tenantId);
    }

    @Transactional
    public ClientResponse updateTcsPin(TenantId tenantId, UUID clientId, String pin, java.time.LocalDate expiry) {
        AccClient client = findActive(tenantId, clientId);
        ClientEditRules.validateTcsPin(pin, expiry, java.time.LocalDate.now());
        boolean clear = pin == null || pin.isBlank();
        client.updateTcsPin(clear ? null : pin.trim(), clear ? null : expiry);
        clientRepo.save(client);
        log.info("TCS PIN {} for acc_client={} tenant={} by={}", clear ? "cleared" : "updated",
                clientId, tenantId, TenantContext.getCurrentUserId());
        return toClientResponse(client, tenantId);
    }

    @Transactional
    public void deleteClient(TenantId tenantId, UUID clientId) {
        AccClient client = findActive(tenantId, clientId);
        BigDecimal outstanding = feeNoteRepo.findOutstanding(tenantId.getValue()).stream()
                .filter(f -> f.getClientId().equals(clientId))
                .map(FeeNote::balance)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (outstanding.compareTo(BigDecimal.ZERO) > 0)
            throw new HandyFlowException(
                    "Cannot archive client with outstanding invoices. Settle all fees first.",
                    HttpStatus.CONFLICT, "CLIENT_HAS_OUTSTANDING_INVOICES");
        client.softDelete();
        clientRepo.save(client);
    }

    @Transactional
    public void markFicaComplete(TenantId tenantId, UUID clientId) {
        AccClient client = findActive(tenantId, clientId);
        client.markFicaComplete();
        clientRepo.save(client);
    }

    @Transactional
    public void markSarsAgentAppointed(TenantId tenantId, UUID clientId) {
        AccClient client = findActive(tenantId, clientId);
        client.markSarsAgentAppointed();
        clientRepo.save(client);
    }

    // ── L4: SARS tax calendar ─────────────────────────────────────────────────

    @Transactional
    public List<TaxDeadlineResponse> generateDeadlines(TenantId tenantId, UUID clientId, int year) {
        AccClient client = findActive(tenantId, clientId);
        List<TaxDeadline> generated = deadlineEngine.generateForClient(client, year);
        List<TaxDeadline> existing = new ArrayList<>(deadlineRepo.findByClient(clientId));

        // Engine-made types for this year that the client's set-up no longer calls for are removed,
        // unless they were already filed or waived. Manual deadlines (OTHER, CIPC) are never touched.
        java.util.Set<String> wanted = new java.util.HashSet<>();
        generated.forEach(d -> wanted.add(key(d)));
        for (TaxDeadline e : existing) {
            if (e.getPeriodYear() != year || !ENGINE_TYPES.contains(e.getDeadlineType())) continue;
            if (wanted.contains(key(e))) continue;
            if ("FILED".equals(e.getStatus()) || "WAIVED".equals(e.getStatus())) continue;
            deadlineRepo.delete(e);
        }
        java.util.Map<String, TaxDeadline> byKey = new java.util.HashMap<>();
        existing.forEach(e -> byKey.put(key(e), e));
        for (TaxDeadline d : generated) {
            TaxDeadline e = byKey.get(key(d));
            if (e == null) deadlineRepo.save(d);
            else if (e.reschedule(d.getStatutoryDueDate(), d.getAdjustedDueDate())) deadlineRepo.save(e);
        }
        return deadlineRepo.findByClient(clientId).stream()
                .filter(d -> d.getPeriodYear() == year)
                .map(this::toDeadlineResponse)
                .sorted(java.util.Comparator.comparing(TaxDeadlineResponse::adjustedDueDate))
                .toList();
    }

    private static final java.util.Set<String> ENGINE_TYPES = java.util.Set.of(
            "VAT201", "ITR14", "ITR12", "ITR12T", "IRP6_P1", "IRP6_P2", "IRP6_P3", "EMP201", "EMP501");

    private static String key(TaxDeadline d) {
        return d.getDeadlineType() + "|" + d.getPeriodYear() + "|" + d.getPeriodMonth();
    }

    @Transactional
    public BulkDeadlineGenerationResponse generateDeadlinesForAllClients(TenantId tenantId, int year) {
        List<AccClient> clients = clientRepo.findAllActive(tenantId, Pageable.unpaged()).getContent();
        int succeeded = 0;
        List<String> failures = new ArrayList<>();
        for (AccClient client : clients) {
            try {
                generateDeadlines(tenantId, client.getId(), year);
                succeeded++;
            } catch (Exception e) {
                log.error("Bulk deadline generation failed for client={} ({}): {}",
                        client.getId(), client.getTradingName(), e.getMessage());
                failures.add(client.getTradingName() + ": " + e.getMessage());
            }
        }
        log.info("Bulk deadline generation for tenant={} year={}: {} succeeded, {} failed",
                tenantId.getValue(), year, succeeded, failures.size());
        return new BulkDeadlineGenerationResponse(clients.size(), succeeded, failures);
    }

    @Transactional(readOnly = true)
    public List<TaxDeadlineResponse> getClientDeadlines(TenantId tenantId, UUID clientId) {
        findActive(tenantId, clientId);
        return deadlineRepo.findByClient(clientId).stream()
                .map(this::toDeadlineResponse)
                .sorted(java.util.Comparator.comparing(TaxDeadlineResponse::adjustedDueDate))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TaxDeadlineResponse> getPortfolioDeadlines(TenantId tenantId, LocalDate from, LocalDate to) {
        return clientAccess.visible(tenantId, deadlineRepo.findUnfiledUpTo(tenantId.getValue(), to), TaxDeadline::getClientId)
                .stream().map(this::toDeadlineResponse)
                .toList();
    }

    @Transactional
    public TaxDeadlineResponse fileFiling(TenantId tenantId, UUID clientId, UUID deadlineId,
                                          FileDeadlineRequest req) {
        findActive(tenantId, clientId);
        TaxDeadline deadline = deadlineRepo.findByClient(clientId).stream()
                .filter(d -> d.getId().equals(deadlineId))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Deadline", deadlineId.toString()));
        deadline.markFiled(req.filedDate(), req.sarsReference(), req.filingAmount());
        deadlineRepo.save(deadline);
        log.info("Filed {} for client={} ref={}", deadline.getDeadlineType(), clientId, req.sarsReference());
        return toDeadlineResponse(deadline);
    }

    // ── L3: Accounting core ───────────────────────────────────────────────────

    @Transactional
    public JournalResponse createJournal(TenantId tenantId, UUID clientId,
                                         CreateJournalRequest req, UUID preparedBy) {
        findActive(tenantId, clientId);
        clientAccess.require(tenantId, clientId);
        engagements.requireNotSignedOff(tenantId, clientId, req.periodYear(), req.periodMonth());

        java.util.Set<UUID> ownAccounts = new java.util.HashSet<>();
        coaAccountRepo.findActiveByClient(clientId).forEach(a -> {
            if (tenantId.getValue().equals(a.getTenantId())) ownAccounts.add(a.getId());
        });
        String problem = JournalRules.problem(req.journalType(), req.journalDate(), req.periodYear(), req.periodMonth(),
                req.lines().stream().map(l -> new JournalRules.Line(l.accountId(), l.debit(), l.credit())).toList(), ownAccounts);
        if (problem != null)
            throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST,
                    problem.startsWith("Journal is not balanced") ? "JOURNAL_UNBALANCED" : "JOURNAL_INVALID");

        AccPeriod period = periodRepo.findByClientAndYearMonth(clientId, req.periodYear(), req.periodMonth())
                .orElseGet(() -> periodRepo.save(
                        AccPeriod.create(tenantId.getValue(), clientId, req.periodYear(), req.periodMonth())));
        if ("LOCKED".equals(period.getStatus())) {
            throw new HandyFlowException(
                    String.format("Period %d/%d is locked and cannot accept new journals",
                            req.periodMonth(), req.periodYear()),
                    HttpStatus.BAD_REQUEST, "PERIOD_LOCKED");
        }

        AccJournal journal = AccJournal.create(tenantId.getValue(), clientId,
                period.getId(), req.reference(), req.description(),
                req.journalType(), req.journalDate(), preparedBy);

        int order = 0;
        for (var line : req.lines()) {
            AccJournalLine jl = (line.debit() != null && line.debit().compareTo(BigDecimal.ZERO) > 0)
                    ? AccJournalLine.debit(tenantId.getValue(), journal.getId(), line.accountId(), line.debit(), line.description(), order++)
                    : AccJournalLine.credit(tenantId.getValue(), journal.getId(), line.accountId(), line.credit(), line.description(), order++);
            journal.getLines().add(jl);
        }

        journalRepo.save(journal);
        log.info("Created journal={} client={} type={}", journal.getReference(), clientId, journal.getJournalType());
        return toJournalResponse(journal);
    }

    @Transactional
    public JournalResponse approveJournal(TenantId tenantId, UUID clientId, UUID journalId, UUID reviewer) {
        clientAccess.require(tenantId, clientId);
        AccJournal journal = journalRepo.findByTenantIdAndId(tenantId.getValue(), journalId)
                .orElseThrow(() -> new ResourceNotFoundException("Journal", journalId.toString()));
        if (!journal.getClientId().equals(clientId)) {
            throw new ResourceNotFoundException("Journal", journalId.toString());
        }
        requirePeriodOpenFor(tenantId, clientId, journal.getPeriodId());
        journal.submitForReview(reviewer);
        journalRepo.save(journal);
        return toJournalResponse(journal);
    }

    // FIX (P0 backlog item 1.8): AccountingService.postJournalEntryWithReview()
    // already rejects same-person creator/poster ("this journal entry was
    // created by you — a different person must post it"); this method
    // never had the equivalent check at all — approve() + post() ran
    // back-to-back with zero comparison against who prepared the journal.
    // Mirrors Accounting's exact pattern, including its same going-forward-
    // only carve-out: preparedBy == null (journals created before this
    // field existed, or via any path that doesn't set it) skips the check
    // rather than blocking, since there's nothing reliable to compare
    // against.
    @Transactional
    public JournalResponse postJournal(TenantId tenantId, UUID clientId, UUID journalId, UUID approver) {
        clientAccess.require(tenantId, clientId);
        AccJournal journal = journalRepo.findByTenantIdAndId(tenantId.getValue(), journalId)
                .orElseThrow(() -> new ResourceNotFoundException("Journal", journalId.toString()));
        if (!journal.getClientId().equals(clientId)) {
            throw new ResourceNotFoundException("Journal", journalId.toString());
        }
        requirePeriodOpenFor(tenantId, clientId, journal.getPeriodId());
        if (journal.getPreparedBy() != null && journal.getPreparedBy().equals(approver)) {
            throw new HandyFlowException(
                    "This journal was prepared by you — a different person must approve and post it",
                    HttpStatus.BAD_REQUEST, "SAME_PERSON");
        }
        journal.approve(approver);
        journal.post();
        journalRepo.save(journal);
        if (journal.getReversesJournalId() != null) {
            journalRepo.findByTenantIdAndId(tenantId.getValue(), journal.getReversesJournalId()).ifPresent(orig -> {
                orig.linkReversal(journal.getId());
                journalRepo.save(orig);
            });
        }
        log.info("Posted journal={} client={}", journal.getReference(), clientId);
        return toJournalResponse(journal);
    }

    /**
     * Undoes a posted journal with an equal and opposite one, dated {@code date} in that month's period. The reversal
     * goes through the same review and posting steps, so a different person posts it.
     */
    @Transactional
    public JournalResponse reverseJournal(TenantId tenantId, UUID clientId, UUID journalId, LocalDate date, String reason, UUID by) {
        clientAccess.require(tenantId, clientId);
        AccJournal orig = journalRepo.findByTenantIdAndId(tenantId.getValue(), journalId)
                .orElseThrow(() -> new ResourceNotFoundException("Journal", journalId.toString()));
        if (!orig.getClientId().equals(clientId)) throw new ResourceNotFoundException("Journal", journalId.toString());
        Integer waiting = jdbc.queryForObject("SELECT count(*) FROM prac_journals WHERE tenant_id = ? AND reverses_journal_id = ?",
                Integer.class, tenantId.getValue(), journalId);
        String problem = JournalReversalRules.problem(orig.getStatus(), orig.getJournalType(), orig.getReversedByJournalId(),
                orig.getReversesJournalId(), waiting != null && waiting > 0, orig.getJournalDate(), date, reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "REVERSAL_REFUSED");
        engagements.requireNotSignedOff(tenantId, clientId, date.getYear(), date.getMonthValue());
        AccPeriod period = periodRepo.findByClientAndYearMonth(clientId, date.getYear(), date.getMonthValue())
                .orElseGet(() -> periodRepo.save(AccPeriod.create(tenantId.getValue(), clientId, date.getYear(), date.getMonthValue())));
        if ("LOCKED".equals(period.getStatus()))
            throw new HandyFlowException(String.format("Period %d/%d is closed. Date the reversal in an open month",
                    date.getMonthValue(), date.getYear()), HttpStatus.BAD_REQUEST, "PERIOD_LOCKED");
        AccJournal rev = AccJournal.reversalOf(orig, period.getId(), JournalReversalRules.reference(orig.getReference()),
                JournalReversalRules.description(orig.getReference(), reason), date, by);
        journalRepo.save(rev);
        log.info("Reversal journal={} of={} client={} by={}", rev.getReference(), orig.getReference(), clientId, by);
        return toJournalResponse(rev);
    }

    /** A journal prepared earlier cannot be posted into a month that has since been closed, or a year signed off. */
    private void requirePeriodOpenFor(TenantId tenantId, UUID clientId, UUID periodId) {
        AccPeriod period = periodRepo.findById(periodId).orElse(null);
        if (period == null) return;
        if ("LOCKED".equals(period.getStatus()))
            throw new HandyFlowException(String.format("Period %d/%d is closed. Reopen it before posting this journal",
                    period.getPeriodMonth(), period.getPeriodYear()), HttpStatus.BAD_REQUEST, "PERIOD_LOCKED");
        engagements.requireNotSignedOff(tenantId, clientId, period.getPeriodYear(), period.getPeriodMonth());
    }

    @Transactional(readOnly = true)
    public Page<JournalResponse> getClientJournals(TenantId tenantId, UUID clientId, Pageable pageable) {
        clientRepo.findActiveById(tenantId, clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Client", clientId.toString()));
        return journalRepo.findByClient(clientId, pageable).map(this::toJournalResponse);
    }

    @Transactional(readOnly = true)
    public TrialBalanceResponse getTrialBalance(TenantId tenantId, UUID clientId, int periodYear, int periodMonth) {
        clientRepo.findActiveById(tenantId, clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Client", clientId.toString()));

        List<AccCoaAccount> accounts = coaAccountRepo.findActiveByClient(clientId);

        Map<UUID, AccJournalLineRepository.AccountBalanceRow> before =
                journalLineRepo.sumByAccountBeforePeriod(clientId, periodYear, periodMonth).stream()
                        .collect(java.util.stream.Collectors.toMap(
                                AccJournalLineRepository.AccountBalanceRow::getAccountId, r -> r));

        Map<UUID, AccJournalLineRepository.AccountBalanceRow> current = periodRepo
                .findByClientAndYearMonth(clientId, periodYear, periodMonth)
                .map(p -> journalLineRepo.sumByAccountForPeriod(clientId, p.getId()).stream()
                        .collect(java.util.stream.Collectors.toMap(
                                AccJournalLineRepository.AccountBalanceRow::getAccountId, r -> r)))
                .orElse(Map.of());

        List<TrialBalanceLine> lines = new ArrayList<>();
        for (AccCoaAccount acc : accounts) {
            AccJournalLineRepository.AccountBalanceRow b = before.get(acc.getId());
            AccJournalLineRepository.AccountBalanceRow c = current.get(acc.getId());
            BigDecimal opening = b != null ? b.getTotalDebit().subtract(b.getTotalCredit()) : BigDecimal.ZERO;
            BigDecimal periodDebits  = c != null ? c.getTotalDebit()  : BigDecimal.ZERO;
            BigDecimal periodCredits = c != null ? c.getTotalCredit() : BigDecimal.ZERO;
            BigDecimal closing = opening.add(periodDebits).subtract(periodCredits);
            lines.add(new TrialBalanceLine(acc.getAccountCode(), acc.getAccountName(), acc.getAccountType(),
                    opening, periodDebits, periodCredits, closing));
        }

        BigDecimal totalDebits = lines.stream().map(TrialBalanceLine::closingBalance)
                .filter(v -> v.compareTo(BigDecimal.ZERO) > 0)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal totalCredits = lines.stream().map(TrialBalanceLine::closingBalance)
                .filter(v -> v.compareTo(BigDecimal.ZERO) < 0)
                .map(BigDecimal::negate)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        boolean balanced = totalDebits.compareTo(totalCredits) == 0;

        return new TrialBalanceResponse(clientId, periodYear, periodMonth, lines, totalDebits, totalCredits, balanced);
    }

    // ── Chart of Accounts ────────────────────────────────────────────────────

    private record StandardAccount(String code, String name, String type,
                                   String subType, boolean vatApplicable, String vatType) {}

    private static final List<StandardAccount> STANDARD_COA = List.of(
            new StandardAccount("1000", "Bank",                 "ASSET",     "Current Asset",      false, null),
            new StandardAccount("1100", "Accounts Receivable",  "ASSET",     "Current Asset",       false, null),
            new StandardAccount("2000", "Accounts Payable",     "LIABILITY", "Current Liability",   false, null),
            new StandardAccount("2100", "VAT Control",          "LIABILITY", "Current Liability",   true,  "OUTPUT"),
            new StandardAccount("3000", "Share Capital",        "EQUITY",    null,                  false, null),
            new StandardAccount("3100", "Retained Earnings",    "EQUITY",    null,                  false, null),
            new StandardAccount("4000", "Sales",                "INCOME",    "Revenue",             true,  "OUTPUT"),
            new StandardAccount("5000", "Cost of Sales",        "EXPENSE",   "Cost of Sales",        true,  "INPUT"),
            new StandardAccount("5100", "Salaries & Wages",     "EXPENSE",   "Operating Expense",   false, null),
            new StandardAccount("5200", "Rent Expense",         "EXPENSE",   "Operating Expense",   true,  "INPUT"),
            new StandardAccount("5300", "Bank Charges",         "EXPENSE",   "Operating Expense",   false, null),
            new StandardAccount("5400", "Professional Fees",    "EXPENSE",   "Operating Expense",   true,  "INPUT")
    );

    @Transactional(readOnly = true)
    public List<CoaAccountResponse> getCoaAccounts(TenantId tenantId, UUID clientId) {
        findActive(tenantId, clientId);
        return coaAccountRepo.findActiveByClient(clientId).stream()
                .map(this::toCoaAccountResponse).toList();
    }

    @Transactional
    public CoaAccountResponse createCoaAccount(TenantId tenantId, UUID clientId, CreateCoaAccountRequest req) {
        findActive(tenantId, clientId);
        AccCoaAccount acc = AccCoaAccount.create(tenantId.getValue(), clientId, req.accountCode(), req.accountName(),
                req.accountType(), req.subType(), req.vatApplicable(), req.vatType());
        coaAccountRepo.save(acc);
        return toCoaAccountResponse(acc);
    }

    @Transactional
    public List<CoaAccountResponse> seedStandardChartOfAccounts(TenantId tenantId, UUID clientId) {
        findActive(tenantId, clientId);
        List<AccCoaAccount> existing = coaAccountRepo.findActiveByClient(clientId);
        if (!existing.isEmpty()) {
            throw new IllegalStateException(
                    "This client already has " + existing.size() + " chart of accounts entries — "
                            + "seeding is only for clients starting from empty, to avoid creating duplicates");
        }
        List<AccCoaAccount> seeded = STANDARD_COA.stream()
                .map(s -> AccCoaAccount.create(tenantId.getValue(), clientId, s.code(), s.name(),
                        s.type(), s.subType(), s.vatApplicable(), s.vatType()))
                .toList();
        coaAccountRepo.saveAll(seeded);
        log.info("Seeded {} standard chart of accounts entries for client={}", seeded.size(), clientId);
        return seeded.stream().map(this::toCoaAccountResponse).toList();
    }

    private CoaAccountResponse toCoaAccountResponse(AccCoaAccount a) {
        return new CoaAccountResponse(a.getId(), a.getAccountCode(), a.getAccountName(), a.getAccountType(),
                a.getSubType(), a.isVatApplicable(), a.getVatType(), a.isActive());
    }

    // ── Client detail ────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Page<FeeNoteResponse> getClientFeeNotes(TenantId tenantId, UUID clientId, Pageable pageable) {
        findActive(tenantId, clientId);
        return feeNoteRepo.findByClient(clientId, pageable).map(this::toFeeNoteResponse);
    }

    @Transactional(readOnly = true)
    public Page<TimeEntryResponse> getClientTimeEntries(TenantId tenantId, UUID clientId, Pageable pageable) {
        findActive(tenantId, clientId);
        return timeEntryRepo.findByClient(clientId, pageable).map(this::toTimeEntryResponse);
    }

    @Transactional(readOnly = true)
    public ClientDetailResponse getClientDetail(TenantId tenantId, UUID clientId, boolean finance) {
        AccClient client = findActive(tenantId, clientId);
        ClientResponse clientResponse = toClientResponse(client, tenantId);

        List<TaxDeadlineResponse> deadlines = getClientDeadlines(tenantId, clientId).stream()
                .limit(10).toList();
        // Fee notes and journals are finance reads: left out unless the caller holds ACCOUNTANT_FINANCE_READ (or the old READ).
        List<FeeNoteResponse> feeNotes = !finance ? List.of() : feeNoteRepo.findByClient(clientId, PageRequest.of(0, 10)).stream()
                .map(this::toFeeNoteResponse).toList();
        List<JournalResponse> journals = !finance ? List.of() : journalRepo.findByClient(clientId, PageRequest.of(0, 10)).stream()
                .map(this::toJournalResponse).toList();
        List<TimeEntryResponse> timeEntries = timeEntryRepo.findByClient(clientId, PageRequest.of(0, 10)).stream()
                .map(this::toTimeEntryResponse).toList();

        return new ClientDetailResponse(clientResponse, deadlines, feeNotes, journals, timeEntries, !finance);
    }

    // ── Client portal — staff-side invite management ────────────────────────

    @Transactional
    public PortalAccessGrantResponse invitePortalUser(TenantId tenantId, UUID clientId,
                                                      String email, UUID invitedBy) {
        AccClient client = findActive(tenantId, clientId);

        var existing = portalGrantRepo.findByTenantAndClient(tenantId.getValue(), clientId).stream()
                .filter(g -> g.getInviteEmail().equalsIgnoreCase(email) && !"REVOKED".equals(g.getStatus()))
                .findFirst().orElse(null);
        if (existing != null && existing.isActive()) {
            throw new IllegalStateException("This email already has portal access for this client");
        }
        AccPortalAccessGrant grant;
        if (existing != null) {
            // A pending invite (expired or not) is sent again with a fresh link, rather than blocking the firm.
            existing.refreshInvite(invitedBy);
            grant = existing;
        } else {
            grant = AccPortalAccessGrant.createInvite(tenantId.getValue(), clientId, email, invitedBy);
        }
        portalGrantRepo.save(grant);

        AccountantProfile profile = profileRepo.findByTenantId(tenantId).orElse(null);
        String firmName = profile != null ? profile.getFirmName() : "your accountant";
        String acceptUrl = frontendUrl + "/accountant/portal/auth/accept-invite?token=" + grant.getInviteToken();

        mailer.send(tenantId, email, "You've been invited to the " + firmName + " client portal",
                ClientEmailContent.portalInvite(client.getTradingName(), firmName, acceptUrl), List.of());

        log.info("Portal invite sent to {} for client={}", email, clientId);
        return toPortalAccessGrantResponse(grant);
    }

    @Transactional(readOnly = true)
    public List<PortalAccessGrantResponse> getPortalAccessGrants(TenantId tenantId, UUID clientId) {
        findActive(tenantId, clientId);
        return portalGrantRepo.findByTenantAndClient(tenantId.getValue(), clientId).stream()
                .map(this::toPortalAccessGrantResponse).toList();
    }

    @Transactional
    public PortalAccessGrantResponse revokePortalAccess(TenantId tenantId, UUID clientId,
                                                        UUID grantId, UUID revokedBy) {
        findActive(tenantId, clientId);
        AccPortalAccessGrant grant = portalGrantRepo.findByTenantIdAndId(tenantId.getValue(), grantId)
                .orElseThrow(() -> new ResourceNotFoundException("PortalAccessGrant", grantId.toString()));
        if (!grant.getClientId().equals(clientId)) {
            throw new ResourceNotFoundException("PortalAccessGrant", grantId.toString());
        }
        grant.revoke(revokedBy);
        portalGrantRepo.save(grant);
        log.info("Portal access revoked for grant={} client={} by={}", grantId, clientId, revokedBy);
        return toPortalAccessGrantResponse(grant);
    }

    private PortalAccessGrantResponse toPortalAccessGrantResponse(AccPortalAccessGrant g) {
        return new PortalAccessGrantResponse(g.getId(), g.getInviteEmail(), g.getStatus(),
                g.getInvitedAt(), g.getAcceptedAt(), g.getRevokedAt());
    }

    // ── L6: Time tracking & billing ───────────────────────────────────────────

    @Transactional
    public TimeEntryResponse logTime(TenantId tenantId, CreateTimeEntryRequest req,
                                     UUID practitionerId, String practitionerName) {
        findActive(tenantId, req.clientId());
        clientAccess.require(tenantId, req.clientId());
        TimeEntry entry = TimeEntry.create(tenantId.getValue(), req.clientId(), practitionerId, practitionerName,
                req.entryDate(), req.activityType(), req.description(),
                req.hours(), req.hourlyRate(), req.billable());
        timeEntryRepo.save(entry);
        return toTimeEntryResponse(entry);
    }

    @Transactional(readOnly = true)
    public List<StaffTimeSummaryResponse> getStaffTimeSummary(TenantId tenantId, LocalDate from, LocalDate to) {
        boolean all = clientAccess.seesAll();
        UUID me = za.co.handyflow.platform.shared.TenantContext.getCurrentUserId();
        return timeEntryRepo.findStaffSummary(tenantId.getValue(), from, to).stream()
                // Finance patch F15: without ACCOUNTANT_ALL_CLIENTS you see your own hours, not the whole practice's
                .filter(p -> all || (me != null && me.equals(p.getPractitionerId())))
                .map(p -> new StaffTimeSummaryResponse(
                        p.getPractitionerId(),
                        p.getPractitionerId() == null ? "Unassigned" : (p.getPractitionerName() != null ? p.getPractitionerName() : "Unknown"),
                        p.getTotalHours(), p.getBillableHours(), p.getTotalBilled(), p.getEntryCount()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<TimeEntryResponse> getUnbilledTime(TenantId tenantId, UUID clientId) {
        return timeEntryRepo.findUnbilledByClient(tenantId.getValue(), clientId).stream()
                .map(this::toTimeEntryResponse).toList();
    }

    /** One unbilled entry with the client's name, so the Time tab needs no client list. */
    public record UnbilledEntry(TimeEntryResponse entry, String clientName) {}

    /** Unbilled time for every client the caller may see (one query, not one per client). */
    @Transactional(readOnly = true)
    public List<UnbilledEntry> getAllUnbilledTime(TenantId tenantId) {
        List<TimeEntry> rows = clientAccess.visible(tenantId, timeEntryRepo.findAllUnbilled(tenantId.getValue()), TimeEntry::getClientId);
        java.util.Map<UUID, String> names = new java.util.HashMap<>();
        clientRepo.findAllById(rows.stream().map(TimeEntry::getClientId).collect(java.util.stream.Collectors.toSet()))
                .forEach(c -> { if (tenantId.getValue().equals(c.getTenantId())) names.put(c.getId(), c.getTradingName()); });
        return rows.stream().filter(t -> names.containsKey(t.getClientId()))
                .map(t -> new UnbilledEntry(toTimeEntryResponse(t), names.get(t.getClientId()))).toList();
    }

    @Transactional
    public TimeEntryResponse updateTimeEntry(TenantId tenantId, UUID entryId, UpdateTimeEntryRequest req) {
        TimeEntry entry = findOwnTimeEntry(tenantId, entryId);
        entry.update(req.entryDate(), req.activityType(), req.description(),
                req.hours(), req.hourlyRate(), req.billable());
        timeEntryRepo.save(entry);
        return toTimeEntryResponse(entry);
    }

    @Transactional
    public void deleteTimeEntry(TenantId tenantId, UUID entryId) {
        TimeEntry entry = findOwnTimeEntry(tenantId, entryId);
        if (!entry.isEditable()) {
            throw new IllegalStateException(
                    "Cannot delete a time entry that has already been billed"
                            + (entry.getInvoiceId() != null ? " (invoice " + entry.getInvoiceId() + ")" : ""));
        }
        timeEntryRepo.delete(entry);
    }

    private TimeEntry findOwnTimeEntry(TenantId tenantId, UUID entryId) {
        TimeEntry entry = timeEntryRepo.findByTenantIdAndId(tenantId.getValue(), entryId)
                .orElseThrow(() -> new ResourceNotFoundException("TimeEntry", entryId.toString()));
        clientAccess.require(tenantId, entry.getClientId());
        return entry;
    }

    @Transactional
    public FeeNoteResponse generateFeeNote(TenantId tenantId, CreateFeeNoteRequest req) {
        findActive(tenantId, req.clientId());
        clientAccess.require(tenantId, req.clientId());

        if (req.fixedFee() != null && req.fixedFee().signum() <= 0)
            throw new HandyFlowException("The fixed fee must be more than zero.", HttpStatus.BAD_REQUEST, "FIXED_FEE_INVALID");

        // A fixed fee with no time ticked bills only that fee: it does not sweep up the client's unbilled time.
        // With no fixed fee and nothing ticked, everything unbilled for this client is billed.
        List<TimeEntry> entries;
        if (!req.timeEntryIds().isEmpty()) {
            entries = req.timeEntryIds().stream().distinct()
                    .map(id -> timeEntryRepo.findByTenantIdAndId(tenantId.getValue(), id)
                            .orElseThrow(() -> new ResourceNotFoundException("TimeEntry", id.toString())))
                    .toList();
        } else if (req.fixedFee() == null) {
            entries = timeEntryRepo.findUnbilledByClient(tenantId.getValue(), req.clientId());
        } else {
            entries = List.of();
        }
        for (TimeEntry e : entries) {
            if (!req.clientId().equals(e.getClientId()))
                throw new HandyFlowException("Time entry " + e.getId() + " belongs to a different client.", HttpStatus.BAD_REQUEST, "TIME_ENTRY_OTHER_CLIENT");
            if (!"UNBILLED".equals(e.getStatus()))
                throw new HandyFlowException("Time entry " + e.getId() + " is not available to bill (it is " + e.getStatus() + ").", HttpStatus.BAD_REQUEST, "TIME_ENTRY_NOT_UNBILLED");
        }

        BigDecimal subtotal = req.fixedFee() != null
                ? req.fixedFee()
                : entries.stream().map(TimeEntry::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (subtotal.signum() <= 0)
            throw new HandyFlowException("There is nothing to bill: no unbilled time and no fixed fee.", HttpStatus.BAD_REQUEST, "NOTHING_TO_BILL");
        FeeNoteRules.checkNew(req.invoiceDate(), req.dueDate(), subtotal);

        BigDecimal vatAmount = req.includeVat()
                ? subtotal.multiply(vatRateProvider.rateFraction()).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        String invoiceNumber = feeNoteNumberGen.next(tenantId, req.invoiceDate());
        FeeNote feeNote = FeeNote.create(tenantId.getValue(), req.clientId(), invoiceNumber,
                req.invoiceDate(), req.dueDate(), subtotal, vatAmount);

        if (req.fixedFee() != null) {
            // One line that adds up to the total. Any time ticked is covered by the fixed fee.
            String desc = req.notes() != null && !req.notes().isBlank() ? req.notes().trim() : "Professional fees";
            feeNote.getLines().add(FeeNoteLine.fixedFeeAtRate(feeNote.getId(), desc, subtotal,
                    req.includeVat() ? vatRateProvider.ratePercent() : BigDecimal.ZERO, 0));
            for (TimeEntry e : entries) { e.markBilled(feeNote.getId()); timeEntryRepo.save(e); }
        } else {
            int order = 0;
            for (TimeEntry e : entries) {
                feeNote.getLines().add(buildFeeNoteLine(feeNote.getId(), e, req.includeVat(), order++));
                e.markBilled(feeNote.getId());
                timeEntryRepo.save(e);
            }
        }

        feeNoteRepo.save(feeNote);
        // Revenue is posted when the fee note is issued (sent), not while it is a draft.

        log.info("Generated fee note={} client={} amount={}", invoiceNumber, req.clientId(), feeNote.getTotal());
        return toFeeNoteResponse(feeNote);
    }

    /**
     * Finance F22: a fee note for a fixed amount with one line and no time entries (a retainer or scheduled service).
     * It does not touch unbilled time, and posts revenue the same way {@link #generateFeeNote} does.
     */
    @Transactional
    public FeeNoteResponse generateFixedFeeNote(TenantId tenantId, UUID clientId, LocalDate invoiceDate, LocalDate dueDate,
                                                BigDecimal amount, String description, boolean includeVat) {
        findActive(tenantId, clientId);
        clientAccess.require(tenantId, clientId);
        FeeNoteRules.checkNew(invoiceDate, dueDate, amount);
        BigDecimal vatAmount = includeVat
                ? amount.multiply(vatRateProvider.rateFraction()).setScale(2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
        String invoiceNumber = feeNoteNumberGen.next(tenantId, invoiceDate);
        FeeNote feeNote = FeeNote.create(tenantId.getValue(), clientId, invoiceNumber, invoiceDate, dueDate, amount, vatAmount);
        feeNote.getLines().add(FeeNoteLine.fixedFeeAtRate(feeNote.getId(), description, amount,
                includeVat ? vatRateProvider.ratePercent() : BigDecimal.ZERO, 0));
        feeNoteRepo.save(feeNote);
        log.info("Generated scheduled fee note={} client={} amount={}", invoiceNumber, clientId, feeNote.getTotal());
        return toFeeNoteResponse(feeNote);
    }

    @Transactional
    public FeeNoteResponse sendFeeNote(TenantId tenantId, UUID feeNoteId) {
        FeeNote feeNote = feeNoteRepo.findByTenantIdAndId(tenantId.getValue(), feeNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeNote", feeNoteId.toString()));
        clientAccess.require(tenantId, feeNote.getClientId());
        AccClient client = clientRepo.findById(feeNote.getClientId())
                .orElseThrow(() -> new ResourceNotFoundException("Client", feeNote.getClientId().toString()));

        FeeNoteRules.checkCanSend(feeNote.getStatus());
        if (feeNote.getTotal().signum() <= 0)
            throw new HandyFlowException("A fee note with no amount cannot be sent.", HttpStatus.BAD_REQUEST, "FEE_NOTE_EMPTY");
        boolean firstIssue = FeeNoteRules.statusChangesOnSend(feeNote.getStatus());
        if (firstIssue) {
            // VAT registered practice: the fee note IS the tax invoice. One number, dated the fee note date, which
            // must be within 21 days of issue (VAT Act s20), so an older draft is re-dated to today first.
            LocalDate today = LocalDate.now();
            if (taxDocuments.settings(tenantId, today).canIssue()) {
                if (feeNote.getInvoiceDate().isBefore(today.minusDays(21))) feeNote.redate(today);
                String number = taxDocuments.issueOnSend(tenantId, feeNote.getId(), feeNote.getClientId(), feeNote.getInvoiceDate(),
                        feeNote.getSubtotal(), feeNote.getVatAmount(), feeNote.getTotal(), TenantContext.getCurrentUserId(), today);
                if (number != null) feeNote.reNumber(number);
            }
        }
        feeNote.markSent();
        feeNoteRepo.save(feeNote);
        // Revenue reaches the ledger once, when the note is issued, dated the invoice date.
        if (firstIssue) posting.postFeeNoteRevenue(tenantId, feeNote, feeNote.getSubtotal(), feeNote.getVatAmount());

        if (client.getContactEmail() != null) {
            String title = feeNote.getInvoiceNumber().startsWith("TI-") ? "Tax invoice" : "Fee note";
            List<za.co.handyflow.platform.shared.EmailService.Attachment> files = List.of();
            try {
                AccountantDocumentService.Pdf pdf = generateFeeNotePdf(tenantId, feeNote.getId());
                files = List.of(new za.co.handyflow.platform.shared.EmailService.Attachment(pdf.fileName(), pdf.bytes(), "application/pdf"));
            } catch (Exception e) {
                log.warn("Fee note {} PDF could not be attached: {}", feeNote.getInvoiceNumber(), e.getMessage());
            }
            mailer.send(tenantId, client.getContactEmail(), title + " " + feeNote.getInvoiceNumber() + " from " + mailer.firmName(tenantId),
                    ClientEmailContent.feeNote(client.getTradingName(), feeNote.getInvoiceNumber(), title,
                            feeNote.balance(), feeNote.getDueDate(), !files.isEmpty()), files);
        }

        return toFeeNoteResponse(feeNote);
    }

    @Transactional
    public FeeNoteResponse recordPayment(TenantId tenantId, UUID feeNoteId, RecordPaymentRequest req,
                                         UUID recordedBy, String recordedByName) {
        FeeNote feeNote = feeNoteRepo.findByTenantIdAndId(tenantId.getValue(), feeNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeNote", feeNoteId.toString()));
        clientAccess.require(tenantId, feeNote.getClientId());
        FeeNoteRules.checkCanPay(feeNote.getStatus(), feeNote.balance(), req.amount(),
                req.paymentDate(), feeNote.getInvoiceDate(), LocalDate.now());

        AccPaymentReceived payment = AccPaymentReceived.create(tenantId.getValue(), feeNoteId,
                feeNote.getClientId(), req.amount(), req.paymentDate(), req.paymentMethod(),
                req.reference(), req.notes(), recordedBy, recordedByName);
        paymentRepo.save(payment);

        BigDecimal totalPaid = paymentRepo.sumByFeeNoteId(feeNoteId);
        feeNote.applyPayment(totalPaid);
        feeNoteRepo.save(feeNote);

        // FIX: backlog 1.6 — was previously nothing here.
        posting.postPayment(tenantId, feeNote, payment.getId(), req.amount(), req.bankAccountId(), req.paymentDate());

        log.info("Recorded payment R{} against fee note={} client={} — status now {}",
                req.amount(), feeNote.getInvoiceNumber(), feeNote.getClientId(), feeNote.getStatus());

        if ("PAID".equals(feeNote.getStatus())) {
            AccClient client = clientRepo.findById(feeNote.getClientId()).orElse(null);
            if (client != null && client.getContactEmail() != null) {
                mailer.send(tenantId, client.getContactEmail(), "Payment received — " + feeNote.getInvoiceNumber(),
                        ClientEmailContent.paymentReceived(client.getTradingName(), feeNote.getInvoiceNumber(),
                                feeNote.getTotal(), req.paymentDate()), List.of());
            }
        }

        return toFeeNoteResponse(feeNote);
    }

    /** Cancel a draft: the time it covered goes back to unbilled. A sent fee note is corrected by a credit note instead. */
    @Transactional
    public FeeNoteResponse cancelFeeNote(TenantId tenantId, UUID feeNoteId) {
        FeeNote feeNote = feeNoteRepo.findByTenantIdAndId(tenantId.getValue(), feeNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeNote", feeNoteId.toString()));
        clientAccess.require(tenantId, feeNote.getClientId());
        FeeNoteRules.checkCanCancel(feeNote.getStatus());
        for (TimeEntry e : timeEntryRepo.findByTenantIdAndInvoiceId(tenantId.getValue(), feeNoteId)) {
            e.releaseFromInvoice();
            timeEntryRepo.save(e);
        }
        feeNote.cancel();
        feeNoteRepo.save(feeNote);
        log.info("Cancelled draft fee note={} tenant={} by={}", feeNote.getInvoiceNumber(), tenantId, TenantContext.getCurrentUserId());
        return toFeeNoteResponse(feeNote);
    }

    /** Write off what is still owed (bad debt). Posts bad debts / receivables. */
    @Transactional
    public FeeNoteResponse writeOffFeeNote(TenantId tenantId, UUID feeNoteId, String reason) {
        FeeNote feeNote = feeNoteRepo.findByTenantIdAndId(tenantId.getValue(), feeNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeNote", feeNoteId.toString()));
        clientAccess.require(tenantId, feeNote.getClientId());
        FeeNoteRules.checkCanWriteOff(feeNote.getStatus(), feeNote.balance(), reason);
        BigDecimal owed = feeNote.balance();
        feeNote.writeOff(reason);
        feeNoteRepo.save(feeNote);
        posting.postWriteOff(tenantId, feeNote, owed, LocalDate.now());
        log.info("Wrote off R{} on fee note={} tenant={} by={}", owed, feeNote.getInvoiceNumber(), tenantId, TenantContext.getCurrentUserId());
        return toFeeNoteResponse(feeNote);
    }

    /** Credit a sent fee note when the practice does not issue tax invoices. Posts the credit to the ledger. */
    @Transactional
    public FeeNoteResponse creditFeeNote(TenantId tenantId, UUID feeNoteId, BigDecimal amount, String reason, UUID by) {
        FeeNote feeNote = feeNoteRepo.findByTenantIdAndId(tenantId.getValue(), feeNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeNote", feeNoteId.toString()));
        clientAccess.require(tenantId, feeNote.getClientId());
        FeeNoteRules.checkCanCredit(feeNote.getStatus(), feeNote.getInvoiceNumber(), feeNote.getTotal(), feeNote.getCreditedAmount(), amount, reason);
        UUID t = tenantId.getValue();
        jdbc.update("INSERT INTO acc_fee_note_credit_sequences (tenant_id, last_seq) VALUES (?, 0) ON CONFLICT (tenant_id) DO NOTHING", t);
        Integer seq = jdbc.queryForObject("UPDATE acc_fee_note_credit_sequences SET last_seq = last_seq + 1 WHERE tenant_id = ? RETURNING last_seq", Integer.class, t);
        String number = String.format("CR-%06d", seq == null ? 1 : seq);
        UUID id = UUID.randomUUID();
        LocalDate today = LocalDate.now();
        jdbc.update("INSERT INTO acc_fee_note_credits (id, tenant_id, client_id, fee_note_id, credit_number, amount, reason, credit_date, created_by) VALUES (?,?,?,?,?,?,?,?,?)",
                id, t, feeNote.getClientId(), feeNote.getId(), number, amount, reason.trim(), java.sql.Date.valueOf(today), by);
        feeNote.applyCredit(amount);
        feeNoteRepo.save(feeNote);
        // No tax invoice means no VAT split here: the credit goes against fee revenue and receivables in full.
        posting.postCreditNote(tenantId, id, number, amount, BigDecimal.ZERO, amount, today);
        log.info("Credited R{} ({}) on fee note={} tenant={} by={}", amount, number, feeNote.getInvoiceNumber(), tenantId, by);
        return toFeeNoteResponse(feeNote);
    }

    @Transactional(readOnly = true)
    public List<PaymentResponse> getPayments(TenantId tenantId, UUID feeNoteId) {
        FeeNote owner = feeNoteRepo.findByTenantIdAndId(tenantId.getValue(), feeNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeNote", feeNoteId.toString()));
        clientAccess.require(tenantId, owner.getClientId());
        return paymentRepo.findByFeeNoteId(feeNoteId).stream()
                .map(this::toPaymentResponse).toList();
    }

    /** The fee note as printed (invoice, tax invoice or fee note, see AccDocRules.invoiceHeading). */
    @Transactional(readOnly = true)
    public AccountantDocumentService.Pdf generateFeeNotePdf(TenantId tenantId, UUID feeNoteId) {
        return documents.feeNote(tenantId, feeNoteId);
    }

    // ── FICA / KYC documents ────────────────────────────────────────────────

    private static final long MAX_FICA_DOC_BYTES = 10L * 1024 * 1024;

    private static final java.util.Set<String> ALLOWED_FICA_DOC_TYPES = java.util.Set.of(
            "application/pdf", "image/jpeg", "image/jpg", "image/png",
            "application/msword",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    );

    @Transactional
    public FicaDocumentResponse uploadFicaDocument(TenantId tenantId, UUID clientId,
                                                   UploadFicaDocumentRequest req,
                                                   UUID uploadedBy, String uploadedByName) {
        findActive(tenantId, clientId);

        String contentType = req.contentType() != null ? req.contentType() : "application/octet-stream";
        if (!ALLOWED_FICA_DOC_TYPES.contains(contentType)) {
            throw new IllegalArgumentException(
                    "Unsupported file type — FICA documents must be a PDF, JPG, PNG, or Word document");
        }

        String fileProblem = FicaFileRules.contentProblem(contentType, req.fileContentBase64());
        if (fileProblem != null) throw new IllegalArgumentException(fileProblem);

        long approxDecodedBytes = (req.fileContentBase64().length() * 3L) / 4;
        if (approxDecodedBytes > MAX_FICA_DOC_BYTES) {
            throw new IllegalArgumentException(
                    "File is too large — maximum attachment size is "
                            + (MAX_FICA_DOC_BYTES / (1024 * 1024)) + "MB");
        }

        AccFicaDocument doc = AccFicaDocument.create(tenantId.getValue(), clientId, req.docType(),
                req.fileName(), req.contentType() != null ? req.contentType() : "application/octet-stream",
                req.fileSizeBytes(), req.fileContentBase64(), req.expiryDate(), uploadedBy, uploadedByName,
                "STAFF");
        ficaDocRepo.save(doc);
        ficaAudit.record(tenantId.getValue(), clientId, doc.getId(), "UPLOADED", doc.getFileName(), doc.getDocType(), uploadedBy, false);
        log.info("FICA document '{}' ({}) uploaded for client={}", req.fileName(), req.docType(), clientId);
        return toFicaDocumentResponse(doc);
    }

    @Transactional(readOnly = true)
    public List<FicaDocumentResponse> getFicaDocuments(TenantId tenantId, UUID clientId) {
        findActive(tenantId, clientId);
        return ficaDocRepo.findSummariesByClient(tenantId.getValue(), clientId).stream()
                .map(p -> new FicaDocumentResponse(p.getId(), p.getDocType(), p.getFileName(),
                        p.getContentType(), p.getFileSizeBytes(), p.isVerified(), p.getVerifiedAt(),
                        p.getExpiryDate(), p.getUploadedByName(), p.getUploadedByType(), p.getCreatedAt()))
                .toList();
    }

    public record FicaDocFile(byte[] content, String contentType, String fileName) {}

    @Transactional
    public FicaDocFile downloadFicaDocument(TenantId tenantId, UUID clientId, UUID docId, UUID by) {
        findActive(tenantId, clientId);
        AccFicaDocument doc = ficaDocRepo.findByTenantIdAndId(tenantId.getValue(), docId)
                .orElseThrow(() -> new ResourceNotFoundException("FicaDocument", docId.toString()));
        if (!doc.getClientId().equals(clientId)) {
            throw new ResourceNotFoundException("FicaDocument", docId.toString());
        }
        byte[] content = java.util.Base64.getDecoder().decode(doc.getFileContentBase64());
        String contentType = doc.getContentType() != null && !doc.getContentType().isBlank()
                ? doc.getContentType() : "application/octet-stream";
        ficaAudit.record(tenantId.getValue(), clientId, docId, "DOWNLOADED", doc.getFileName(), doc.getDocType(), by, false);
        return new FicaDocFile(content, contentType, doc.getFileName());
    }

    @Transactional
    public FicaDocumentResponse verifyFicaDocument(TenantId tenantId, UUID clientId, UUID docId, UUID verifiedBy) {
        findActive(tenantId, clientId);
        AccFicaDocument doc = ficaDocRepo.findByTenantIdAndId(tenantId.getValue(), docId)
                .orElseThrow(() -> new ResourceNotFoundException("FicaDocument", docId.toString()));
        if (!doc.getClientId().equals(clientId)) {
            throw new ResourceNotFoundException("FicaDocument", docId.toString());
        }
        doc.markVerified(verifiedBy);
        ficaDocRepo.save(doc);
        ficaAudit.record(tenantId.getValue(), clientId, docId, "VERIFIED", doc.getFileName(), doc.getDocType(), verifiedBy, false);
        log.info("FICA document {} verified for client={} by={}", docId, clientId, verifiedBy);
        return toFicaDocumentResponse(doc);
    }

    @Transactional
    public void deleteFicaDocument(TenantId tenantId, UUID clientId, UUID docId, UUID by) {
        findActive(tenantId, clientId);
        AccFicaDocument doc = ficaDocRepo.findByTenantIdAndId(tenantId.getValue(), docId)
                .orElseThrow(() -> new ResourceNotFoundException("FicaDocument", docId.toString()));
        if (!doc.getClientId().equals(clientId)) {
            throw new ResourceNotFoundException("FicaDocument", docId.toString());
        }
        ficaAudit.record(tenantId.getValue(), clientId, docId, "DELETED", doc.getFileName(), doc.getDocType(), by, false);
        ficaDocRepo.delete(doc);
        log.info("FICA document {} deleted for client={} by={}", docId, clientId, by);
    }

    private FicaDocumentResponse toFicaDocumentResponse(AccFicaDocument d) {
        return new FicaDocumentResponse(d.getId(), d.getDocType(), d.getFileName(), d.getContentType(),
                d.getFileSizeBytes(), d.isVerified(), d.getVerifiedAt(), d.getExpiryDate(),
                d.getUploadedByName(), d.getUploadedByType(), d.getCreatedAt());
    }

    @Transactional(readOnly = true)
    public List<FeeNoteResponse> getOutstandingInvoices(TenantId tenantId) {
        return clientAccess.visible(tenantId, feeNoteRepo.findAllUnpaid(tenantId.getValue()), FeeNote::getClientId).stream()
                .map(this::toFeeNoteResponse).toList();
    }

    // ── L7: Portfolio dashboard ───────────────────────────────────────────────

    @Transactional(readOnly = true)
    public PortfolioDashboardResponse getPortfolioDashboard(TenantId tenantId, boolean finance) {
        List<AccClient> clients = clientAccess.visible(tenantId,
                clientRepo.findAllActive(tenantId, Pageable.unpaged()).getContent(), AccClient::getId);
        java.util.Set<UUID> visibleIds = clients.stream().map(AccClient::getId).collect(java.util.stream.Collectors.toSet());
        int total     = clients.size();
        int highRisk  = (int) clients.stream().filter(c -> "HIGH".equals(c.getRiskRating())).count();
        int ficaGap   = (int) clients.stream().filter(c -> !c.isFicaCompleted()).count();

        LocalDate now   = LocalDate.now();
        LocalDate in30  = now.plusDays(30);
        LocalDate in7   = now.plusDays(7);

        List<TaxDeadline> allDeadlines = deadlineRepo.findInDateRange(tenantId.getValue(), now, in30).stream()
                .filter(d -> visibleIds.contains(d.getClientId())).toList();
        int overdue    = (int) deadlineRepo.findOverdue(now).stream()
                .filter(d -> clients.stream().anyMatch(c -> c.getId().equals(d.getClientId()))).count();
        int upcoming   = allDeadlines.size();
        int thisMonth  = (int) allDeadlines.stream()
                .filter(d -> d.getAdjustedDueDate().getMonthValue() == now.getMonthValue()).count();

        List<TaxDeadlineResponse> urgent = deadlineRepo.findInDateRange(tenantId.getValue(), now, in7).stream()
                .filter(d -> visibleIds.contains(d.getClientId()))
                .map(this::toDeadlineResponse).toList();

        BigDecimal totalWip = !finance ? BigDecimal.ZERO : clients.stream()
                .map(c -> timeEntryRepo.sumWipByClient(c.getId()))
                .filter(java.util.Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<FeeNote> outstanding = !finance ? List.<FeeNote>of() : feeNoteRepo.findOutstanding(tenantId.getValue()).stream()
                .filter(f -> visibleIds.contains(f.getClientId())).toList();
        BigDecimal totalOutstanding = outstanding.stream()
                .map(FeeNote::balance).reduce(BigDecimal.ZERO, BigDecimal::add);

        return new PortfolioDashboardResponse(
                total, total, overdue, upcoming, thisMonth,
                totalWip, totalOutstanding,
                urgent,
                outstanding.stream().map(this::toFeeNoteResponse).toList(),
                highRisk, ficaGap, !finance);
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private AccClient findActive(TenantId tenantId, UUID clientId) {
        return clientRepo.findActiveById(tenantId, clientId)
                .orElseThrow(() -> new ResourceNotFoundException("Client", clientId.toString()));
    }

    private ClientResponse toClientResponse(AccClient c, TenantId tenantId) {
        List<TaxDeadline> deadlines = deadlineRepo.findByClient(c.getId());
        int overdue = (int) deadlines.stream().filter(d -> "OVERDUE".equals(d.getStatus())).count();
        int open    = (int) deadlines.stream().filter(d -> "PENDING".equals(d.getStatus())).count();
        BigDecimal wip = timeEntryRepo.sumWipByClient(c.getId());
        BigDecimal outstanding = feeNoteRepo.findOutstanding(tenantId.getValue()).stream()
                .filter(f -> f.getClientId().equals(c.getId()))
                .map(FeeNote::balance).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new ClientResponse(
                c.getId(), c.getEntityType(), c.getTradingName(), c.getRegisteredName(),
                c.getRegistrationNumber(), c.getTaxReferenceNumber(), c.getVatNumber(),
                c.getVatCategory(), c.getYearEndMonth(), c.getRiskRating(),
                c.isFicaCompleted(), c.isSarsAgentAppointed(), c.getTcsPin(), c.getTcsPinExpiry(),
                c.getOnboardingStatus(), c.getContactEmail(), c.getContactPhone(),
                c.getAddressStreet(), c.getAddressSuburb(), c.getAddressCity(),
                c.getAddressProvince(), c.getAddressPostalCode(),
                open, overdue, wip != null ? wip : BigDecimal.ZERO, outstanding, c.getCreatedAt(),
                c.isClientDeadlineRemindersEnabled(), c.isPayeRegistered(), c.isProvisionalTaxpayer());
    }

    @Transactional
    public ClientResponse setClientDeadlineRemindersEnabled(TenantId tenantId, UUID clientId, boolean enabled) {
        AccClient client = findActive(tenantId, clientId);
        client.setClientDeadlineRemindersEnabled(enabled);
        clientRepo.save(client);
        return toClientResponse(client, tenantId);
    }

    private TaxDeadlineResponse toDeadlineResponse(TaxDeadline d) {
        int days = (int) ChronoUnit.DAYS.between(LocalDate.now(), d.getAdjustedDueDate());
        String clientName = clientRepo.findById(d.getClientId())
                .map(AccClient::getTradingName).orElse("Unknown");
        return new TaxDeadlineResponse(
                d.getId(), d.getClientId(), clientName, d.getDeadlineType(),
                d.getPeriodYear(), d.getPeriodMonth(), d.getStatutoryDueDate(),
                d.getAdjustedDueDate(), d.getStatus(), d.getFiledDate(),
                d.getSarsReference(), d.getFilingAmount(), days, d.getNotes());
    }

    private JournalResponse toJournalResponse(AccJournal j) {
        List<UUID> accountIds = j.getLines().stream().map(AccJournalLine::getAccountId).distinct().toList();
        Map<UUID, AccCoaAccount> accountsById = accountIds.isEmpty() ? Map.of()
                : coaAccountRepo.findByIdIn(accountIds).stream()
                .collect(java.util.stream.Collectors.toMap(AccCoaAccount::getId, a -> a));

        List<JournalLineResponse> lines = j.getLines().stream()
                .map(l -> {
                    AccCoaAccount acc = accountsById.get(l.getAccountId());
                    return new JournalLineResponse(l.getId(), l.getAccountId(),
                            acc != null ? acc.getAccountCode() : null,
                            acc != null ? acc.getAccountName() : null,
                            l.getDescription(), l.getDebit(), l.getCredit(),
                            l.getVatAmount(), l.getVatType(), l.getLineOrder());
                })
                .toList();
        return new JournalResponse(j.getId(), j.getClientId(), j.getPeriodId(),
                j.getReference(), j.getDescription(), j.getJournalType(), j.getStatus(),
                j.getJournalDate(), j.totalDebits(), j.totalCredits(), j.isBalanced(),
                lines, j.getCreatedAt(), j.getReversedByJournalId(), j.getReversesJournalId());
    }

    private TimeEntryResponse toTimeEntryResponse(TimeEntry t) {
        return new TimeEntryResponse(t.getId(), t.getClientId(), t.getPractitionerId(),
                t.getEntryDate(), t.getActivityType(), t.getDescription(),
                t.getHours(), t.getHourlyRate(), t.lineTotal(),
                t.isBillable(), t.getStatus(), t.getInvoiceId(), t.getCreatedAt());
    }

    private FeeNoteResponse toFeeNoteResponse(FeeNote f) {
        BigDecimal paid = f.getAmountPaid();
        BigDecimal balance = f.balance();
        int daysOverdue = f.getDueDate().isBefore(LocalDate.now()) && FeeNoteRules.OPEN.contains(f.getStatus())
                ? (int) ChronoUnit.DAYS.between(f.getDueDate(), LocalDate.now()) : 0;
        String clientName = clientRepo.findById(f.getClientId())
                .map(AccClient::getTradingName).orElse("Unknown");
        List<FeeNoteLineResponse> lines = f.getLines().stream()
                .map(l -> new FeeNoteLineResponse(l.getId(), l.getDescription(),
                        l.getQuantity(), l.getUnitPrice(), l.getVatRate(), l.getAmount()))
                .toList();
        return new FeeNoteResponse(f.getId(), f.getClientId(), clientName, f.getInvoiceNumber(),
                f.getInvoiceDate(), f.getDueDate(), f.getSubtotal(), f.getVatAmount(),
                f.getTotal(), paid, balance, f.getStatus(), daysOverdue, lines, f.getCreatedAt(),
                f.getCreditedAmount(), FeeNoteRules.refundDue(f.getTotal(), f.getAmountPaid(), f.getCreditedAmount()));
    }

    private PaymentResponse toPaymentResponse(AccPaymentReceived p) {
        return new PaymentResponse(p.getId(), p.getFeeNoteId(), p.getAmount(), p.getPaymentDate(),
                p.getPaymentMethod(), p.getReference(), p.getNotes(), p.getRecordedByName(), p.getCreatedAt());
    }

    private FeeNoteLine buildFeeNoteLine(UUID feeNoteId, TimeEntry e, boolean includeVat, int order) {
        return FeeNoteLine.forTimeEntry(feeNoteId, e, includeVat, vatRateProvider.ratePercent(), order);
    }

    // ── Practice profile ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(TenantId tenantId) {
        return profileRepo.findByTenantId(tenantId)
                .map(this::toProfileResponse)
                .orElse(null);
    }

    @Transactional
    public ProfileResponse upsertProfile(TenantId tenantId, CreateProfileRequest req) {
        AccountantProfile profile = profileRepo.findByTenantId(tenantId)
                .orElse(null);
        if (profile == null) {
            profile = AccountantProfile.create(tenantId, req.firmName(), req.practiceNumber(),
                    req.vatNumber(), req.contactEmail(), req.contactPhone(),
                    req.defaultHourlyRate(), req.yearEndMonth());
        } else {
            profile.update(req.firmName(), req.practiceNumber(), req.vatNumber(),
                    req.contactEmail(), req.contactPhone(),
                    req.defaultHourlyRate(), req.yearEndMonth());
        }
        profile.updateAddress(req.addressStreet(), req.addressSuburb(), req.addressCity(),
                req.addressProvince(), req.addressPostalCode());
        profileRepo.save(profile);
        return toProfileResponse(profile);
    }

    private ProfileResponse toProfileResponse(AccountantProfile p) {
        return new ProfileResponse(p.getId(), p.getFirmName(), p.getPracticeNumber(),
                p.getRegistrationNumber(), p.getVatNumber(), p.getContactEmail(),
                p.getContactPhone(), p.getDefaultHourlyRate(), p.getYearEndMonth(),
                p.getCreatedAt(),
                p.getAddressStreet(), p.getAddressSuburb(), p.getAddressCity(),
                p.getAddressProvince(), p.getAddressPostalCode());
    }
}