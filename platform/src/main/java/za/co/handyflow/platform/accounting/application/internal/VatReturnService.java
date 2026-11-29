package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.domain.model.AccVatPeriod;
import za.co.handyflow.platform.accounting.domain.repository.AccAccountRepository;
import za.co.handyflow.platform.accounting.domain.repository.AccVatPeriodRepository;
import za.co.handyflow.platform.accounting.domain.rules.AggregateRules;
import za.co.handyflow.platform.accounting.domain.rules.Vat201Rules;
import za.co.handyflow.platform.accounting.domain.rules.VatClosingRules;
import za.co.handyflow.platform.accounting.domain.rules.VatReturnRules;
import za.co.handyflow.platform.accounting.dto.Vat201ReturnResponse;
import za.co.handyflow.platform.accounting.dto.VatPeriodResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.VatRateProvider;

import java.sql.Date;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A VAT period's return: the VAT201 boxes, attaching it, closing the period and reopening it (audit section 2).
 *
 * <p>The ledger is the source of truth: output and input VAT come from the VAT accounts for the period, and the preparer
 * only describes them (see {@link Vat201Rules}). A period is closed only when it has ended, a VAT201 has been attached and
 * still agrees with the ledger, nothing dated in it is waiting to be posted and the return has no problems
 * ({@link VatClosingRules}). A closed period then takes no journals dated inside it ({@code PeriodLockService.requireOpen}),
 * until it is reopened with a reason.</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class VatReturnService {

    private final AccVatPeriodRepository periods;
    private final AccAccountRepository accounts;
    private final LedgerAggregates aggregates;
    private final VatReturnStore store;
    private final JdbcTemplate jdbc;
    private final AccountingClock clock;
    private final VatRateProvider vatRate;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.audittrail.application.AuditTrailFacade auditTrail;

    // ── reading ────────────────────────────────────────────────────────────────

    /** The return for a period as it stands now: ledger totals, the entries, every box, and what blocks attaching or closing. */
    @Transactional(readOnly = true)
    public Vat201ReturnResponse get(TenantId tenantId, UUID periodId) {
        AccVatPeriod period = load(tenantId, periodId);
        return view(tenantId, period, store.entries(tenantId.getValue(), periodId));
    }

    // ── changing ───────────────────────────────────────────────────────────────

    /**
     * Saves what the preparer entered for the boxes the ledger cannot supply. Any change takes the attachment off the
     * period: the return has to be attached again, and checked, before the period can be closed.
     */
    @Transactional
    public Vat201ReturnResponse saveEntries(TenantId tenantId, UUID periodId, Vat201Rules.Entries entries) {
        store.lock(tenantId.getValue(), periodId);
        AccVatPeriod period = load(tenantId, periodId);
        requireOpen(period, "The VAT201 entries can only be changed while the period is open");
        String problem = Vat201Rules.entryProblem(entries);
        if (problem != null) throw new IllegalArgumentException(problem);
        Vat201Rules.Entries saved = entries == null ? Vat201Rules.Entries.empty() : entries;
        store.saveEntries(tenantId.getValue(), periodId, saved);
        store.clearSnapshot(tenantId.getValue(), periodId);
        period.clearAttachment();
        periods.save(period);
        log.info("[VAT] Saved VAT201 entries period={} tenant={}", periodId, tenantId);
        return view(tenantId, period, saved);
    }

    /**
     * Works out the return from the ledger and the saved entries and attaches it to the period. Safe to repeat: it replaces
     * what was attached. Refused while the return has problems.
     */
    @Transactional
    public VatPeriodResponse attach(TenantId tenantId, UUID periodId) {
        store.lock(tenantId.getValue(), periodId);
        AccVatPeriod period = load(tenantId, periodId);
        requireOpen(period, "Only OPEN periods can have a VAT201 result attached");
        Vat201Rules.Entries entries = store.entries(tenantId.getValue(), periodId);
        VatReturnRules.Result ledger = ledger(tenantId, period);
        Vat201Rules.Result built = Vat201Rules.build(ledger.outputVat(), ledger.inputVat(), vatRate.ratePercent(), entries);
        if (!built.problems().isEmpty()) throw new IllegalArgumentException(String.join("; ", built.problems()));

        Instant now = Instant.now();
        period.attachVat201Result(ledger.outputVat(), ledger.inputVat());
        period.markAttached();
        periods.save(period);
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("attachedAt", now.toString());
        snapshot.put("ratePercent", vatRate.ratePercent());
        snapshot.put("ledgerOutputVat", ledger.outputVat());
        snapshot.put("ledgerInputVat", ledger.inputVat());
        snapshot.put("entries", entries);
        snapshot.put("boxes", built.boxes());
        snapshot.put("warnings", built.warnings());
        store.saveSnapshot(tenantId.getValue(), periodId, snapshot);
        log.info("[VAT] Attached VAT201 period={} output={} input={} tenant={}", periodId, ledger.outputVat(), ledger.inputVat(), tenantId);
        return toResponse(period);
    }

    /** Closes the period when {@link VatClosingRules} allows it; from then on the ledger takes nothing dated inside it. */
    @Transactional
    public VatPeriodResponse close(TenantId tenantId, UUID periodId, UUID by) {
        store.lock(tenantId.getValue(), periodId);
        AccVatPeriod period = load(tenantId, periodId);
        Vat201ReturnResponse now = view(tenantId, period, store.entries(tenantId.getValue(), periodId));
        if (!now.closeProblems().isEmpty())
            throw new HandyFlowException(String.join(". ", now.closeProblems()), HttpStatus.CONFLICT, "VAT_CLOSE_BLOCKED");
        period.close(by);
        periods.save(period);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("periodStart", String.valueOf(period.getPeriodStart()));
        after.put("periodEnd", String.valueOf(period.getPeriodEnd()));
        after.put("outputVat", String.valueOf(now.boxes().b13()));
        after.put("inputVat", String.valueOf(now.boxes().b19()));
        after.put("vatPayable", String.valueOf(now.boxes().b20()));
        if (auditTrail != null) auditTrail.record(tenantId, "VAT_PERIOD_CLOSED", "VAT_PERIOD", periodId, null, after);
        log.info("[VAT] Closed VAT period={} {}..{} payable={} tenant={} by={}", periodId, period.getPeriodStart(), period.getPeriodEnd(),
                now.boxes().b20(), tenantId, by);
        return toResponse(period);
    }

    /**
     * Opens a closed period again so a correction can be made, with the reason. The VAT201 has to be attached afresh before
     * it can be closed again. Only one period is open at a time.
     */
    @Transactional
    public VatPeriodResponse reopen(TenantId tenantId, UUID periodId, String reason, UUID by) {
        store.lock(tenantId.getValue(), periodId);
        AccVatPeriod period = load(tenantId, periodId);
        String otherOpen = periods.findOpenPeriod(tenantId)
                .filter(p -> !p.getId().equals(periodId))
                .map(p -> p.getPeriodStart() + " to " + p.getPeriodEnd()).orElse(null);
        String problem = VatClosingRules.reopenProblem(period.getStatus(), reason, otherOpen);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "VAT_REOPEN_REFUSED");
        Map<String, Object> before = new LinkedHashMap<>();
        before.put("status", period.getStatus());
        before.put("closedAt", String.valueOf(period.getClosedAt()));
        period.reopen(by, reason.trim());
        periods.save(period);
        store.clearSnapshot(tenantId.getValue(), periodId);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("status", "OPEN");
        after.put("reason", reason.trim());
        if (auditTrail != null) auditTrail.record(tenantId, "VAT_PERIOD_REOPENED", "VAT_PERIOD", periodId, before, after);
        log.warn("[VAT] REOPENED VAT period={} {}..{} tenant={} by={} reason={}", periodId, period.getPeriodStart(), period.getPeriodEnd(),
                tenantId, by, reason.trim());
        return toResponse(period);
    }

    // ── helpers ────────────────────────────────────────────────────────────────

    private AccVatPeriod load(TenantId tenantId, UUID periodId) {
        return periods.findByTenantAndId(tenantId, periodId)
                .orElseThrow(() -> new ResourceNotFoundException("VatPeriod", periodId.toString()));
    }

    private static void requireOpen(AccVatPeriod period, String message) {
        if (!"OPEN".equals(period.getStatus())) throw new IllegalStateException(message);
    }

    /** The VAT in the ledger for the period: VAT Output (2100) and the VAT asset account, from journals dated inside it. */
    private VatReturnRules.Result ledger(TenantId tenantId, AccVatPeriod period) {
        List<VatReturnRules.Acct> accts = accounts.findAllIncludingInactive(tenantId).stream()
                .map(a -> new VatReturnRules.Acct(a.getId(), a.getAccountCode(), a.getAccountType(), a.getAccountSubtype()))
                .toList();
        List<VatReturnRules.Line> lines = AggregateRules.vatLines(
                aggregates.sumsByAccount(tenantId.getValue(), period.getPeriodStart(), period.getPeriodEnd()));
        return VatReturnRules.compute(accts, lines);
    }

    private long draftJournals(TenantId tenantId, AccVatPeriod period) {
        Long n = jdbc.queryForObject("""
                SELECT count(*) FROM acc_journal_entries
                 WHERE tenant_id = ? AND status = 'DRAFT' AND deleted_at IS NULL AND entry_date BETWEEN ? AND ?""",
                Long.class, tenantId.getValue(), Date.valueOf(period.getPeriodStart()), Date.valueOf(period.getPeriodEnd()));
        return n == null ? 0 : n;
    }

    private Vat201ReturnResponse view(TenantId tenantId, AccVatPeriod period, Vat201Rules.Entries entries) {
        VatReturnRules.Result ledger = ledger(tenantId, period);
        Vat201Rules.Result built = Vat201Rules.build(ledger.outputVat(), ledger.inputVat(), vatRate.ratePercent(), entries);
        VatClosingRules.Facts facts = new VatClosingRules.Facts(period.getStatus(), period.getPeriodStart(), period.getPeriodEnd(),
                clock.today(tenantId), period.getVat201AttachedAt() != null, period.getOutputVat(), period.getInputVat(),
                ledger.outputVat(), ledger.inputVat(), "OPEN".equals(period.getStatus()) ? draftJournals(tenantId, period) : 0,
                built.problems());
        List<String> closeProblems = VatClosingRules.closeProblems(facts);
        return new Vat201ReturnResponse(period.getId(), period.getPeriodStart(), period.getPeriodEnd(), period.getStatus(),
                vatRate.ratePercent(), ledger.outputVat(), ledger.inputVat(), entries == null ? Vat201Rules.Entries.empty() : entries,
                built.boxes(), built.problems(), built.warnings(), closeProblems, period.getVat201AttachedAt(), period.getClosedAt());
    }

    private static VatPeriodResponse toResponse(AccVatPeriod v) {
        return new VatPeriodResponse(v.getId(), v.getPeriodStart(), v.getPeriodEnd(), v.getStatus(),
                v.getOutputVat(), v.getInputVat(), v.getVatPayable(), v.getVat201AttachedAt(), v.getClosedAt());
    }
}
