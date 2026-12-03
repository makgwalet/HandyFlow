package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accountant.application.internal.UsageRules.Month;
import za.co.handyflow.platform.accountant.application.internal.UsageRules.Point;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Counts how much of the Accountant module a practice uses, today and by month. Measures only; nothing is limited. */
@Slf4j
@Service("accountantUsageService")
@RequiredArgsConstructor
public class UsageService {

    public record Report(Point today, List<Month> months) {}

    private final JdbcTemplate jdbc;

    /** The counts as they are right now, without saving anything. */
    @Transactional(readOnly = true)
    public Point measure(UUID t, LocalDate today) {
        Date monthStart = Date.valueOf(today.withDayOfMonth(1));
        long[] docs = {0, 0};
        jdbc.query("SELECT COUNT(*), COALESCE(SUM(file_size_bytes), 0) FROM acc_workpaper_files WHERE tenant_id = ?", rs -> { docs[0] = rs.getLong(1); docs[1] = rs.getLong(2); }, t);
        return new Point(today,
                one("SELECT COUNT(*) FROM acc_clients WHERE tenant_id = ? AND active AND deleted_at IS NULL", t),
                one("""
                    SELECT COUNT(DISTINCT u.id) FROM users u JOIN user_roles ur ON ur.user_id = u.id
                      JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id
                     WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND p.name LIKE 'ACCOUNTANT\\_%'""", t),
                one("SELECT COUNT(DISTINCT portal_user_id) FROM acc_portal_access_grants WHERE tenant_id = ? AND status = 'ACTIVE' AND portal_user_id IS NOT NULL", t),
                one("SELECT COUNT(*) FROM acc_branches WHERE tenant_id = ? AND active", t),
                one("SELECT COUNT(*) FROM acc_fee_notes WHERE tenant_id = ? AND status <> 'DRAFT' AND invoice_date >= ?", t, monthStart),
                one("SELECT COUNT(*) FROM acc_tax_documents WHERE tenant_id = ? AND issue_date >= ?", t, monthStart),
                one("SELECT COUNT(*) FROM acc_document_requests WHERE tenant_id = ? AND created_at >= ?", t, monthStart),
                (int) Math.min(docs[0], Integer.MAX_VALUE), docs[1]);
    }

    /** Saves today's counts, replacing any already saved today. */
    @Transactional
    public void capture(UUID t, LocalDate today) {
        Point p = measure(t, today);
        jdbc.update("""
                INSERT INTO acc_usage_snapshots (tenant_id, snapshot_date, active_clients, staff_users, portal_users, branches, fee_notes_month,
                                                 tax_documents_month, doc_requests_month, documents_stored, storage_bytes)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, snapshot_date) DO UPDATE SET active_clients = EXCLUDED.active_clients, staff_users = EXCLUDED.staff_users,
                    portal_users = EXCLUDED.portal_users, branches = EXCLUDED.branches, fee_notes_month = EXCLUDED.fee_notes_month,
                    tax_documents_month = EXCLUDED.tax_documents_month, doc_requests_month = EXCLUDED.doc_requests_month,
                    documents_stored = EXCLUDED.documents_stored, storage_bytes = EXCLUDED.storage_bytes""",
                t, Date.valueOf(today), p.activeClients(), p.staffUsers(), p.portalUsers(), p.branches(), p.feeNotesMonth(), p.taxDocumentsMonth(),
                p.docRequestsMonth(), p.documentsStored(), p.storageBytes());
    }

    /** Every practice that has any Accountant data. One that fails is logged and does not stop the others. */
    public int captureAll(LocalDate today) {
        List<UUID> tenants = jdbc.query("SELECT DISTINCT tenant_id FROM acc_clients", (rs, i) -> rs.getObject(1, UUID.class));
        int n = 0;
        for (UUID t : tenants) {
            try { capture(t, today); n++; } catch (RuntimeException e) { log.error("Usage snapshot failed for tenant {}", t, e); }
        }
        return n;
    }

    @Transactional(readOnly = true)
    public Report report(TenantId tenantId, int months, LocalDate today) {
        int window = Math.max(1, Math.min(months, 36));
        LocalDate from = today.withDayOfMonth(1).minusMonths(window - 1L);
        List<Point> pts = jdbc.query("""
                SELECT snapshot_date, active_clients, staff_users, portal_users, branches, fee_notes_month, tax_documents_month, doc_requests_month,
                       documents_stored, storage_bytes FROM acc_usage_snapshots WHERE tenant_id = ? AND snapshot_date >= ? ORDER BY snapshot_date""",
                (rs, i) -> new Point(rs.getDate(1).toLocalDate(), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getInt(6), rs.getInt(7),
                        rs.getInt(8), rs.getInt(9), rs.getLong(10)),
                tenantId.getValue(), Date.valueOf(from));
        return new Report(measure(tenantId.getValue(), today), UsageRules.byMonth(pts));
    }

    private int one(String sql, Object... args) { Integer n = jdbc.queryForObject(sql, Integer.class, args); return n == null ? 0 : n; }
}
