package za.co.handyflow.platform.debtcollection.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.debtcollection.application.internal.PrescriptionRules.Assessment;
import za.co.handyflow.platform.debtcollection.application.internal.PrescriptionRules.Settings;
import za.co.handyflow.platform.invoicing.application.InvoicingFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Settings, interruptions, and the list of cases whose debt may be time-barred. The date counted from is the oldest due
 * date among the case's invoices that are still outstanding; a case whose invoices cannot be found has no date and is
 * only counted. Nothing here changes a case or stops collection.
 */
@Service
@RequiredArgsConstructor
public class PrescriptionService {

    private final JdbcTemplate jdbc;
    private final InvoicingFacade invoicingFacade;

    public record WatchRow(UUID caseId, String caseNumber, String debtorName, BigDecimal totalOutstanding, String status,
                           LocalDate originalDebtDate, Assessment assessment) {}
    public record Watch(boolean enabled, List<WatchRow> rows, int unknownCount) {}
    public record Event(UUID id, LocalDate eventDate, String note) {}

    private record CaseRow(UUID id, String number, String debtor, BigDecimal outstanding, String status, LocalDate lastReceipt, LocalDate lastEvent, List<UUID> invoices) {}

    @Transactional(readOnly = true)
    public Settings settings(TenantId tenantId) {
        List<Settings> rows = jdbc.query("SELECT enabled, years, warn_days, payments_interrupt, source_note, verified_by_counsel FROM debtcollection_prescription_settings WHERE tenant_id = ?",
                (rs, i) -> new Settings(rs.getBoolean(1), rs.getInt(2), rs.getInt(3), rs.getBoolean(4), rs.getString(5), rs.getBoolean(6)), tenantId.getValue());
        return rows.isEmpty() ? PrescriptionRules.defaults() : rows.get(0);
    }

    @Transactional
    public Settings save(TenantId tenantId, Settings s) {
        String problem = PrescriptionRules.settingsProblem(s);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_PRESCRIPTION_SETTINGS");
        jdbc.update("INSERT INTO debtcollection_prescription_settings (tenant_id, enabled, years, warn_days, payments_interrupt, source_note, verified_by_counsel, updated_at) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, now()) ON CONFLICT (tenant_id) DO UPDATE SET enabled = EXCLUDED.enabled, years = EXCLUDED.years, "
                        + "warn_days = EXCLUDED.warn_days, payments_interrupt = EXCLUDED.payments_interrupt, source_note = EXCLUDED.source_note, "
                        + "verified_by_counsel = EXCLUDED.verified_by_counsel, updated_at = now()",
                tenantId.getValue(), s.enabled(), s.years(), s.warnDays(), s.paymentsInterrupt(), s.sourceNote(), s.verifiedByCounsel());
        return s;
    }

    static final String CASES_SQL =
            "SELECT c.id, c.case_number, c.debtor_name, c.total_outstanding, c.status, "
                    + "(SELECT max(e.effective_date) FROM debtcollection_recovery_entries e WHERE e.case_id = c.id AND e.tenant_id = c.tenant_id AND e.entry_type = 'PAYMENT' "
                    + "  AND NOT EXISTS (SELECT 1 FROM debtcollection_recovery_entries r WHERE r.reversal_of_id = e.id)) AS last_receipt, "
                    + "(SELECT max(p.event_date) FROM debtcollection_prescription_events p WHERE p.case_id = c.id AND p.tenant_id = c.tenant_id) AS last_event, "
                    + "ARRAY(SELECT ci.invoice_id FROM debtcollection_case_invoices ci WHERE ci.case_id = c.id) AS invoices "
                    + "FROM debtcollection_cases c WHERE c.tenant_id = ? AND c.deleted_at IS NULL AND c.total_outstanding > 0 "
                    + "AND c.status NOT IN ('CLOSED', 'WRITTEN_OFF', 'SETTLED')";

    /** Open cases with an amount outstanding that are past the limit or close to it, soonest first. Empty and enabled=false while the watch is off. */
    @Transactional(readOnly = true)
    public Watch watch(TenantId tenantId, LocalDate today) {
        Settings s = settings(tenantId);
        if (!s.enabled()) return new Watch(false, List.of(), 0);
        Map<UUID, LocalDate> due = new HashMap<>();
        for (var inv : invoicingFacade.findOutstandingInvoices(tenantId)) if (inv.dueDate() != null) due.put(inv.id(), inv.dueDate());
        List<CaseRow> cases = jdbc.query(CASES_SQL, (rs, i) -> {
            java.sql.Date receipt = rs.getDate(6), event = rs.getDate(7);
            java.sql.Array arr = rs.getArray(8);
            List<UUID> ids = new java.util.ArrayList<>();
            if (arr != null) for (Object o : (Object[]) arr.getArray()) ids.add((UUID) o);
            return new CaseRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getString(5),
                    receipt == null ? null : receipt.toLocalDate(), event == null ? null : event.toLocalDate(), ids);
        }, tenantId.getValue());
        List<WatchRow> all = cases.stream().map(c -> {
            LocalDate debt = c.invoices().stream().map(due::get).filter(java.util.Objects::nonNull).min(Comparator.naturalOrder()).orElse(null);
            return new WatchRow(c.id(), c.number(), c.debtor(), c.outstanding(), c.status(), debt, PrescriptionRules.assess(s, debt, c.lastReceipt(), c.lastEvent(), today));
        }).toList();
        int unknown = (int) all.stream().filter(r -> "UNKNOWN".equals(r.assessment().band())).count();
        List<WatchRow> flagged = all.stream().filter(r -> "EXPIRED".equals(r.assessment().band()) || "EXPIRING".equals(r.assessment().band()))
                .sorted(Comparator.comparing(r -> r.assessment().daysLeft())).toList();
        return new Watch(true, flagged, unknown);
    }

    @Transactional
    public Event recordEvent(TenantId tenantId, UUID caseId, LocalDate eventDate, String note, UUID userId) {
        Integer exists = jdbc.queryForObject("SELECT count(*) FROM debtcollection_cases WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL", Integer.class, tenantId.getValue(), caseId);
        if (exists == null || exists == 0) throw new za.co.handyflow.platform.shared.ResourceNotFoundException("DebtCollectionCase", caseId.toString());
        String problem = PrescriptionRules.eventProblem(eventDate, note, LocalDate.now());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "INVALID_PRESCRIPTION_EVENT");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO debtcollection_prescription_events (id, tenant_id, case_id, event_date, note, recorded_by) VALUES (?, ?, ?, ?, ?, ?)",
                id, tenantId.getValue(), caseId, java.sql.Date.valueOf(eventDate), note.trim(), userId);
        return new Event(id, eventDate, note.trim());
    }

    @Transactional(readOnly = true)
    public List<Event> events(TenantId tenantId, UUID caseId) {
        return jdbc.query("SELECT id, event_date, note FROM debtcollection_prescription_events WHERE tenant_id = ? AND case_id = ? ORDER BY event_date DESC, created_at DESC",
                (rs, i) -> new Event(rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getString(3)), tenantId.getValue(), caseId);
    }
}
