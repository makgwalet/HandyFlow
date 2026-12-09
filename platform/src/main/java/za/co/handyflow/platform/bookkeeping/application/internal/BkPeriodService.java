package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookkeeping.domain.model.BkPeriod;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkBankTransactionRepository;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkJournalEntryRepository;
import za.co.handyflow.platform.bookkeeping.domain.repository.BkPeriodRepository;
import za.co.handyflow.platform.bookkeeping.dto.BkPeriodDtos;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.bookkeeping.dto.BkPeriodResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A client's monthly bookkeeping period — materializes on first use via
 * {@link #resolveOrCreate}, mirroring {@code AccountantService}'s own
 * resolve-or-create logic for {@code AccPeriod} (per {@code BkPeriod}'s
 * own Javadoc): the caller never pre-creates periods, {@code
 * BkJournalService} calls this to find-or-create the OPEN period for a
 * given entry date before it will let a journal entry be created there.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BkPeriodService {

    private final BkPeriodRepository periodRepository;
    private final BkBankTransactionRepository transactionRepository;
    private final BkJournalEntryRepository journalEntryRepository;
    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;
    private final BkClientAccessService access;
    private final BkSettingsService settings;

    @Transactional(readOnly = true)
    public Page<BkPeriodResponse> getPeriods(TenantId tenantId, UUID clientId, Pageable pageable) {
        access.require(tenantId, clientId);
        return periodRepository.findAllForClient(tenantId, clientId, pageable).map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public BkPeriodResponse getPeriod(TenantId tenantId, UUID id) {
        return toResponse(findAccessible(tenantId, id));
    }

    /** Find-or-create the period covering {@code date} for this client — package-visible for {@code BkJournalService}. */
    @Transactional
    BkPeriod resolveOrCreate(TenantId tenantId, UUID clientId, LocalDate date) {
        int year = date.getYear();
        int month = date.getMonthValue();
        return periodRepository.findByClientAndYearMonth(tenantId, clientId, year, month)
                .orElseGet(() -> {
                    BkPeriod created = periodRepository.save(BkPeriod.create(tenantId, clientId, year, month));
                    log.info("Bookkeeping period created client={} tenant={} {}/{}", clientId, tenantId.getValue(), year, month);
                    return created;
                });
    }

    /** What is still open in the month; the screen asks this before it offers to close. */
    @Transactional(readOnly = true)
    public BkPeriodDtos.CloseCheck closeCheck(TenantId tenantId, UUID id) {
        BkPeriod period = findAccessible(tenantId, id);
        int unreconciled = unreconciled(tenantId, period);
        int drafts = (int) journalEntryRepository.countDraftsInPeriod(tenantId, period.getId());
        int unsigned = unsignedBankAccounts(tenantId, period), queries = openQueries(tenantId, period), unreviewed = unreviewedReconciliations(tenantId, period);
        return new BkPeriodDtos.CloseCheck(unreconciled, drafts, unsigned, queries, unreviewed, BkPeriodRules.blockers(unreconciled, drafts, unsigned, queries, unreviewed));
    }

    @Transactional
    public BkPeriodResponse close(TenantId tenantId, UUID id, UUID closedBy, BkPeriodDtos.CloseRequest req) {
        BkPeriod period = findAccessible(tenantId, id);
        int unreconciled = unreconciled(tenantId, period);
        int drafts = (int) journalEntryRepository.countDraftsInPeriod(tenantId, period.getId());
        boolean ack = req != null && Boolean.TRUE.equals(req.acknowledge());
        String note = req == null || req.note() == null ? null : req.note().trim();
        int unsigned = unsignedBankAccounts(tenantId, period), queries = openQueries(tenantId, period), unreviewed = unreviewedReconciliations(tenantId, period);
        String problem = BkPeriodRules.closeProblem(unreconciled, drafts, unsigned, queries, unreviewed, ack, note);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "PERIOD_CLOSE_BLOCKED");

        period.close(closedBy);
        periodRepository.save(period);
        event(tenantId, period, "CLOSED", note, unreconciled, drafts, closedBy);
        trail.record(tenantId, "BK_PERIOD_CLOSED", "BK_PERIOD", period.getId(), Map.of("status", "OPEN"),
                Map.of("status", "CLOSED", "unreconciled", unreconciled, "drafts", drafts, "unsignedBankAccounts", unsigned,
                        "openQueries", queries, "unreviewedReconciliations", unreviewed, "note", note == null ? "" : note));
        log.info("Bookkeeping period closed id={} tenant={}", id, tenantId);
        return toResponse(period);
    }

    @Transactional
    public BkPeriodResponse reopen(TenantId tenantId, UUID id, UUID reopenedBy, BkPeriodDtos.ReopenRequest req) {
        String reason = req == null || req.reason() == null ? null : req.reason().trim();
        String problem = BkPeriodRules.reopenProblem(reason);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "REOPEN_REASON_REQUIRED");
        BkPeriod period = findAccessible(tenantId, id);
        Map<String, Object> before = Map.of("status", "CLOSED", "closedBy", String.valueOf(period.getClosedBy()),
                "closedAt", String.valueOf(period.getClosedAt()));
        period.reopen();
        periodRepository.save(period);
        event(tenantId, period, "REOPENED", reason, 0, 0, reopenedBy);
        trail.record(tenantId, "BK_PERIOD_REOPENED", "BK_PERIOD", period.getId(), before,
                Map.of("status", "OPEN", "reason", reason));
        log.info("Bookkeeping period reopened id={} tenant={}", id, tenantId);
        return toResponse(period);
    }

    @Transactional(readOnly = true)
    public List<BkPeriodDtos.Event> events(TenantId tenantId, UUID id) {
        findAccessible(tenantId, id);
        return jdbc.query("SELECT e.id, e.event, e.note, e.unreconciled, e.drafts, e.done_by, u.first_name || ' ' || u.last_name AS done_by_name, e.done_at " +
                        "FROM bk_period_events e LEFT JOIN users u ON u.id = e.done_by " +
                        "WHERE e.tenant_id = ? AND e.period_id = ? ORDER BY e.done_at DESC",
                (rs, n) -> new BkPeriodDtos.Event(rs.getObject("id", UUID.class), rs.getString("event"), rs.getString("note"),
                        rs.getInt("unreconciled"), rs.getInt("drafts"), rs.getObject("done_by", UUID.class), rs.getString("done_by_name"),
                        rs.getTimestamp("done_at").toInstant()),
                tenantId.getValue(), id);
    }

    /** Every close and reopen across a client's months, newest first, with the month each is about. Capped so a long-standing client stays quick. */
    @Transactional(readOnly = true)
    public List<BkPeriodDtos.ClientEvent> clientEvents(TenantId tenantId, UUID clientId) {
        access.require(tenantId, clientId);
        return jdbc.query("SELECT e.id, e.event, e.note, e.unreconciled, e.drafts, e.done_by, u.first_name || ' ' || u.last_name AS done_by_name, e.done_at, p.period_year, p.period_month " +
                        "FROM bk_period_events e JOIN bk_periods p ON p.id = e.period_id AND p.tenant_id = e.tenant_id LEFT JOIN users u ON u.id = e.done_by " +
                        "WHERE e.tenant_id = ? AND e.client_id = ? ORDER BY e.done_at DESC LIMIT 200",
                (rs, n) -> new BkPeriodDtos.ClientEvent(rs.getObject("id", UUID.class), rs.getString("event"), rs.getString("note"),
                        rs.getInt("unreconciled"), rs.getInt("drafts"), rs.getObject("done_by", UUID.class), rs.getString("done_by_name"),
                        rs.getTimestamp("done_at").toInstant(), rs.getInt("period_year"), rs.getInt("period_month")),
                tenantId.getValue(), clientId);
    }

    /** Active bank accounts of the client with no current signed reconciliation for this month. */
    private int unsignedBankAccounts(TenantId tenantId, BkPeriod period) {
        Integer n = jdbc.queryForObject("""
                SELECT COUNT(*) FROM bk_bank_accounts b WHERE b.tenant_id = ? AND b.client_id = ? AND b.active = true AND b.deleted_at IS NULL
                   AND NOT EXISTS (SELECT 1 FROM bk_reconciliations r WHERE r.bank_account_id = b.id AND r.period_year = ? AND r.period_month = ?
                                      AND r.superseded_at IS NULL)""",
                Integer.class, tenantId.getValue(), period.getClientId(), period.getPeriodYear(), period.getPeriodMonth());
        return n == null ? 0 : n;
    }

    /** Current signed reconciliations for the month that nobody has reviewed. Always 0 while the review setting is off, so nothing changes for anyone who has not turned it on. */
    private int unreviewedReconciliations(TenantId tenantId, BkPeriod period) {
        if (!settings.reconciliationReviewOn(tenantId)) return 0;
        Integer n = jdbc.queryForObject("""
                SELECT COUNT(*) FROM bk_reconciliations r WHERE r.tenant_id = ? AND r.client_id = ? AND r.period_year = ? AND r.period_month = ?
                   AND r.superseded_at IS NULL AND r.reviewed_at IS NULL""",
                Integer.class, tenantId.getValue(), period.getClientId(), period.getPeriodYear(), period.getPeriodMonth());
        return n == null ? 0 : n;
    }

    /** Client queries still waiting for an answer (queries carry no month, so this is the client's whole open list). */
    private int openQueries(TenantId tenantId, BkPeriod period) {
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM bk_client_queries WHERE tenant_id = ? AND client_id = ? AND status = 'OPEN'",
                Integer.class, tenantId.getValue(), period.getClientId());
        return n == null ? 0 : n;
    }

    private int unreconciled(TenantId tenantId, BkPeriod period) {
        LocalDate from = LocalDate.of(period.getPeriodYear(), period.getPeriodMonth(), 1);
        return (int) transactionRepository.countUnreconciledInRange(tenantId, period.getClientId(), from, from.withDayOfMonth(from.lengthOfMonth()));
    }

    private void event(TenantId tenantId, BkPeriod period, String event, String note, int unreconciled, int drafts, UUID by) {
        jdbc.update("INSERT INTO bk_period_events (id, tenant_id, client_id, period_id, event, note, unreconciled, drafts, done_by) " +
                        "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID(), tenantId.getValue(), period.getClientId(), period.getId(), event, note, unreconciled, drafts, by);
    }

    /** The month, after checking the person may see its client (client assignments, 0479). */
    private BkPeriod findAccessible(TenantId tenantId, UUID id) {
        BkPeriod p = findActive(tenantId, id);
        access.require(tenantId, p.getClientId());
        return p;
    }

    BkPeriod findActive(TenantId tenantId, UUID id) {
        return periodRepository.findActiveById(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("BkPeriod", id.toString()));
    }

    private BkPeriodResponse toResponse(BkPeriod p) {
        return new BkPeriodResponse(p.getId(), p.getClientId(), p.getPeriodYear(), p.getPeriodMonth(),
                p.getStatus(), p.getClosedAt(), p.getClosedBy(), p.getCreatedAt());
    }
}
