package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/** Daily practice-wide counts behind the Needs attention trends. Not filtered by client: only people who see all clients may read them. */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttentionSnapshotService {

    public record Point(LocalDate date, int overdueDeadlines, int deadlinesNext14, int clientsLateDocuments, int clientsFicaGap,
                        BigDecimal unbilledWip, BigDecimal wipOver60, BigDecimal overdueDebtors, int serviceRunsDue) {}
    public record Metric(String key, String label, boolean money, List<BigDecimal> values, BigDecimal latest,
                         BigDecimal difference, BigDecimal percent, String direction) {}
    public record Trends(boolean hidden, int days, List<LocalDate> dates, List<Metric> metrics) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;

    /** Takes today's snapshot for one practice, replacing one already taken today. */
    @Transactional
    public void capture(UUID tenant, LocalDate today) {
        Date d = Date.valueOf(today);
        int overdue = one("SELECT COUNT(*) FROM acc_tax_deadlines d JOIN acc_clients c ON c.id = d.client_id WHERE d.tenant_id = ? AND c.active AND c.deleted_at IS NULL AND d.status IN ('PENDING','OVERDUE') AND d.adjusted_due_date < ?", tenant, d);
        int next14 = one("SELECT COUNT(*) FROM acc_tax_deadlines d JOIN acc_clients c ON c.id = d.client_id WHERE d.tenant_id = ? AND c.active AND c.deleted_at IS NULL AND d.status = 'PENDING' AND d.adjusted_due_date BETWEEN ? AND ?", tenant, d, Date.valueOf(today.plusDays(PracticeAttentionRules.DEADLINE_WINDOW_DAYS)));
        int lateDocs = one("SELECT COUNT(DISTINCT r.client_id) FROM acc_document_requests r JOIN acc_clients c ON c.id = r.client_id WHERE r.tenant_id = ? AND c.active AND c.deleted_at IS NULL AND r.status IN ('PENDING','PARTIAL') AND r.due_date < ?", tenant, d);
        int fica = one("""
                SELECT COUNT(*) FROM acc_clients c WHERE c.tenant_id = ? AND c.active AND c.deleted_at IS NULL
                   AND (NOT c.fica_completed OR EXISTS (SELECT 1 FROM acc_fica_documents f WHERE f.client_id = c.id AND f.expiry_date < ?))""", tenant, d);
        BigDecimal wip = money("SELECT COALESCE(SUM(hours * hourly_rate), 0) FROM acc_time_entries WHERE tenant_id = ? AND status = 'UNBILLED' AND billable AND entry_date <= ?", tenant, d);
        BigDecimal wip60 = money("SELECT COALESCE(SUM(hours * hourly_rate), 0) FROM acc_time_entries WHERE tenant_id = ? AND status = 'UNBILLED' AND billable AND entry_date < ?", tenant, Date.valueOf(today.minusDays(60)));
        BigDecimal debtors = money("""
                SELECT COALESCE(SUM(GREATEST(f.total - f.credited_amount - COALESCE((SELECT SUM(p.amount) FROM acc_payments_received p WHERE p.fee_note_id = f.id), 0), 0)), 0)
                  FROM acc_fee_notes f WHERE f.tenant_id = ? AND f.status IN ('SENT','PARTIAL','OVERDUE') AND f.due_date < ?""", tenant, d);
        int runs = one("SELECT COUNT(*) FROM acc_service_runs r JOIN acc_service_schedules s ON s.id = r.schedule_id WHERE r.tenant_id = ? AND r.status = 'DUE' AND s.status = 'ACTIVE' AND r.run_date <= ?", tenant, d);
        jdbc.update("""
                INSERT INTO acc_attention_snapshots (tenant_id, snapshot_date, overdue_deadlines, deadlines_next_14, clients_late_documents, clients_fica_gap,
                                                     unbilled_wip, wip_over_60, overdue_debtors, service_runs_due)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, snapshot_date) DO UPDATE SET overdue_deadlines = EXCLUDED.overdue_deadlines,
                    deadlines_next_14 = EXCLUDED.deadlines_next_14, clients_late_documents = EXCLUDED.clients_late_documents,
                    clients_fica_gap = EXCLUDED.clients_fica_gap, unbilled_wip = EXCLUDED.unbilled_wip, wip_over_60 = EXCLUDED.wip_over_60,
                    overdue_debtors = EXCLUDED.overdue_debtors, service_runs_due = EXCLUDED.service_runs_due""",
                tenant, d, overdue, next14, lateDocs, fica, wip, wip60, debtors, runs);
    }

    /** Every practice that has clients. */
    @Transactional
    public int captureAll(LocalDate today) {
        List<UUID> tenants = jdbc.query("SELECT DISTINCT tenant_id FROM acc_clients WHERE deleted_at IS NULL", (rs, i) -> rs.getObject(1, UUID.class));
        int n = 0;
        for (UUID t : tenants) {
            try { capture(t, today); n++; } catch (RuntimeException e) { log.error("Attention snapshot failed for tenant {}", t, e); }
        }
        return n;
    }

    @Transactional(readOnly = true)
    public Trends trends(TenantId tenantId, int days, LocalDate today) {
        int window = Math.max(7, Math.min(days, 365));
        if (!access.seesAll()) return new Trends(true, window, List.of(), List.of());
        List<Point> pts = jdbc.query("""
                SELECT snapshot_date, overdue_deadlines, deadlines_next_14, clients_late_documents, clients_fica_gap, unbilled_wip, wip_over_60, overdue_debtors, service_runs_due
                  FROM acc_attention_snapshots WHERE tenant_id = ? AND snapshot_date >= ? ORDER BY snapshot_date""",
                (rs, i) -> new Point(rs.getDate(1).toLocalDate(), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5),
                        rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getInt(9)),
                tenantId.getValue(), Date.valueOf(today.minusDays(window)));
        List<LocalDate> dates = pts.stream().map(Point::date).toList();
        List<Metric> m = new ArrayList<>();
        m.add(metric("overdueDeadlines", "Overdue deadlines", false, pts.stream().map(p -> BigDecimal.valueOf(p.overdueDeadlines())).toList()));
        m.add(metric("clientsLateDocuments", "Clients late with documents", false, pts.stream().map(p -> BigDecimal.valueOf(p.clientsLateDocuments())).toList()));
        m.add(metric("clientsFicaGap", "Clients with a FICA gap", false, pts.stream().map(p -> BigDecimal.valueOf(p.clientsFicaGap())).toList()));
        m.add(metric("unbilledWip", "Unbilled work", true, pts.stream().map(Point::unbilledWip).toList()));
        m.add(metric("wipOver60", "Unbilled work over 60 days", true, pts.stream().map(Point::wipOver60).toList()));
        m.add(metric("overdueDebtors", "Overdue debtors", true, pts.stream().map(Point::overdueDebtors).toList()));
        m.add(metric("serviceRunsDue", "Recurring runs waiting to be billed", false, pts.stream().map(p -> BigDecimal.valueOf(p.serviceRunsDue())).toList()));
        return new Trends(false, window, dates, m);
    }

    private static Metric metric(String key, String label, boolean money, List<BigDecimal> values) {
        var c = AttentionTrendRules.change(values);
        return new Metric(key, label, money, values, values.isEmpty() ? null : values.get(values.size() - 1), c.difference(), c.percent(), c.direction());
    }

    private int one(String sql, Object... args) { Integer n = jdbc.queryForObject(sql, Integer.class, args); return n == null ? 0 : n; }
    private BigDecimal money(String sql, Object... args) { BigDecimal n = jdbc.queryForObject(sql, BigDecimal.class, args); return n == null ? BigDecimal.ZERO : n; }
}
