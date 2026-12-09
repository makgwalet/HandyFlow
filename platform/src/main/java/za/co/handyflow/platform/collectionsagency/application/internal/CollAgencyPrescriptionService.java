package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyPrescriptionRules.Assessment;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyPrescriptionRules.Settings;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Settings, interruptions, and the list of accounts whose debt may be time-barred. */
@Service
@RequiredArgsConstructor
public class CollAgencyPrescriptionService {

    private final JdbcTemplate jdbc;
    private final CollAgencyDebtorAccountService accountService;

    public record WatchRow(UUID accountId, UUID clientId, String debtorName, String accountReference, java.math.BigDecimal currentBalance,
                           String status, LocalDate originalDebtDate, Assessment assessment) {}
    public record Watch(boolean enabled, List<WatchRow> rows, int unknownCount) {}
    public record Event(UUID id, LocalDate eventDate, String note) {}

    @Transactional(readOnly = true)
    public Settings settings(TenantId tenantId) {
        List<Settings> rows = jdbc.query("SELECT enabled, years, warn_days, payments_interrupt, source_note, verified_by_counsel FROM collagency_prescription_settings WHERE tenant_id = ?",
                (rs, i) -> new Settings(rs.getBoolean(1), rs.getInt(2), rs.getInt(3), rs.getBoolean(4), rs.getString(5), rs.getBoolean(6)), tenantId.getValue());
        return rows.isEmpty() ? CollAgencyPrescriptionRules.defaults() : rows.get(0);
    }

    @Transactional
    public Settings save(TenantId tenantId, Settings s) {
        String problem = CollAgencyPrescriptionRules.settingsProblem(s);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_PRESCRIPTION_SETTINGS");
        jdbc.update("INSERT INTO collagency_prescription_settings (tenant_id, enabled, years, warn_days, payments_interrupt, source_note, verified_by_counsel, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, now()) ON CONFLICT (tenant_id) DO UPDATE SET enabled = EXCLUDED.enabled, years = EXCLUDED.years, "
                        + "warn_days = EXCLUDED.warn_days, payments_interrupt = EXCLUDED.payments_interrupt, source_note = EXCLUDED.source_note, "
                        + "verified_by_counsel = EXCLUDED.verified_by_counsel, updated_at = now()",
                tenantId.getValue(), s.enabled(), s.years(), s.warnDays(), s.paymentsInterrupt(), s.sourceNote(), s.verifiedByCounsel());
        return s;
    }

    /** Open accounts with a balance, soonest to expire first. Empty and enabled=false while the watch is off. */
    @Transactional(readOnly = true)
    public Watch watch(TenantId tenantId, LocalDate today) {
        Settings s = settings(tenantId);
        if (!s.enabled()) return new Watch(false, List.of(), 0);
        List<WatchRow> all = jdbc.query(
                "SELECT a.id, a.client_id, a.debtor_name, a.account_reference, a.current_balance, a.status, a.original_debt_date, "
                        + "(SELECT max(t.transaction_date) FROM collagency_trust_transactions t WHERE t.debtor_account_id = a.id AND t.transaction_type = 'RECEIPT' "
                        + "  AND NOT EXISTS (SELECT 1 FROM collagency_trust_transactions r WHERE r.reverses_transaction_id = t.id)) AS last_receipt, "
                        + "(SELECT max(e.event_date) FROM collagency_prescription_events e WHERE e.debtor_account_id = a.id AND e.tenant_id = a.tenant_id) AS last_event "
                        + "FROM collagency_debtor_accounts a WHERE a.tenant_id = ? AND a.deleted_at IS NULL AND a.current_balance > 0 "
                        + "AND a.status NOT IN ('RECOVERED', 'RETURNED_TO_CLIENT', 'WRITTEN_OFF', 'CLOSED')",
                (rs, i) -> {
                    java.sql.Date debt = rs.getDate(7), receipt = rs.getDate(8), event = rs.getDate(9);
                    LocalDate d = debt == null ? null : debt.toLocalDate();
                    Assessment a = CollAgencyPrescriptionRules.assess(s, d, receipt == null ? null : receipt.toLocalDate(),
                            event == null ? null : event.toLocalDate(), today);
                    return new WatchRow(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                            rs.getBigDecimal(5), rs.getString(6), d, a);
                }, tenantId.getValue());
        int unknown = (int) all.stream().filter(r -> "UNKNOWN".equals(r.assessment().band())).count();
        List<WatchRow> flagged = all.stream().filter(r -> "EXPIRED".equals(r.assessment().band()) || "EXPIRING".equals(r.assessment().band()))
                .sorted(Comparator.comparing(r -> r.assessment().daysLeft())).toList();
        return new Watch(true, flagged, unknown);
    }

    @Transactional
    public Event recordEvent(TenantId tenantId, UUID debtorAccountId, LocalDate eventDate, String note, UUID userId) {
        accountService.findActive(tenantId, debtorAccountId); // 404s if the account isn't this tenant's
        String problem = CollAgencyPrescriptionRules.eventProblem(eventDate, note, LocalDate.now());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_PRESCRIPTION_EVENT");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO collagency_prescription_events (id, tenant_id, debtor_account_id, event_date, note, recorded_by) VALUES (?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), debtorAccountId, java.sql.Date.valueOf(eventDate), note.trim(), userId);
        return new Event(id, eventDate, note.trim());
    }

    @Transactional(readOnly = true)
    public List<Event> events(TenantId tenantId, UUID debtorAccountId) {
        return jdbc.query("SELECT id, event_date, note FROM collagency_prescription_events WHERE tenant_id = ? AND debtor_account_id = ? ORDER BY event_date DESC, created_at DESC",
                (rs, i) -> new Event(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getString(3)), tenantId.getValue(), debtorAccountId);
    }
}
