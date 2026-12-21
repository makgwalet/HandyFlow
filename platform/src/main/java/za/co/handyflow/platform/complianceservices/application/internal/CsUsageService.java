package za.co.handyflow.platform.complianceservices.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.complianceservices.domain.model.CsUsageRules;
import za.co.handyflow.platform.complianceservices.domain.model.CsUsageRules.Month;
import za.co.handyflow.platform.complianceservices.domain.model.CsUsageRules.Point;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Counts how much of the Compliance Services module a practice uses, today and by month. Measures only; nothing is limited. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CsUsageService {

    public record Report(Point today, List<Month> months) {}

    private final JdbcTemplate jdbc;
    private final FeatureGuard featureGuard;

    /** The counts as they are right now, without saving anything. */
    @Transactional(readOnly = true)
    public Point measure(UUID t, LocalDate today) {
        Date monthStart = Date.valueOf(today.withDayOfMonth(1));
        return new Point(today,
                one("SELECT COUNT(*) FROM compliance_service_clients WHERE tenant_id = ? AND status = 'ACTIVE'", t),
                one("""
                    SELECT COUNT(DISTINCT u.id) FROM users u JOIN user_roles ur ON ur.user_id = u.id
                      JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id
                     WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND p.name LIKE 'COMPLIANCE\\_SERVICES\\_%'""", t),
                one("SELECT COUNT(DISTINCT portal_user_id) FROM compliance_portal_grants WHERE tenant_id = ? AND status = 'ACTIVE' AND portal_user_id IS NOT NULL", t),
                one("SELECT COUNT(*) FROM compliance_agreements WHERE tenant_id = ? AND status = 'ACTIVE'", t),
                one("SELECT COUNT(*) FROM compliance_sms_log WHERE tenant_id = ? AND outcome = 'HANDED_OVER' AND run_date >= ?", t, monthStart),
                one("SELECT COUNT(*) FROM compliance_quotes WHERE tenant_id = ? AND created_at >= ?", t, java.sql.Timestamp.valueOf(today.withDayOfMonth(1).atStartOfDay())));
    }

    /** Saves today's counts, replacing any already saved today. */
    @Transactional
    public void capture(UUID t, LocalDate today) {
        Point p = measure(t, today);
        jdbc.update("""
                INSERT INTO compliance_usage_snapshots (tenant_id, snapshot_date, active_clients, staff_users, portal_users, active_agreements, sms_month, quotes_month)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (tenant_id, snapshot_date) DO UPDATE SET active_clients = EXCLUDED.active_clients, staff_users = EXCLUDED.staff_users,
                    portal_users = EXCLUDED.portal_users, active_agreements = EXCLUDED.active_agreements, sms_month = EXCLUDED.sms_month, quotes_month = EXCLUDED.quotes_month""",
                t, Date.valueOf(today), p.activeClients(), p.staffUsers(), p.portalUsers(), p.activeAgreements(), p.smsMonth(), p.quotesMonth());
    }

    /** Every practice that has clients and still has the module. One that fails is logged and does not stop the others. */
    public int captureAll(LocalDate today) {
        List<UUID> tenants = jdbc.query("SELECT DISTINCT tenant_id FROM compliance_service_clients", (rs, i) -> rs.getObject(1, UUID.class));
        int n = 0;
        for (UUID t : tenants) {
            try {
                if (!featureGuard.hasModuleFor(TenantId.of(t), "complianceservices")) continue;
                capture(t, today);
                n++;
            } catch (RuntimeException e) {
                log.error("Compliance usage snapshot failed for tenant {}", t, e);
            }
        }
        return n;
    }

    @Transactional(readOnly = true)
    public Report report(TenantId tenantId, int months, LocalDate today) {
        int window = Math.max(1, Math.min(months, 36));
        LocalDate from = today.withDayOfMonth(1).minusMonths(window - 1L);
        List<Point> pts = jdbc.query("""
                SELECT snapshot_date, active_clients, staff_users, portal_users, active_agreements, sms_month, quotes_month
                  FROM compliance_usage_snapshots WHERE tenant_id = ? AND snapshot_date >= ? ORDER BY snapshot_date""",
                (rs, i) -> new Point(rs.getDate(1).toLocalDate(), rs.getInt(2), rs.getInt(3), rs.getInt(4), rs.getInt(5), rs.getInt(6), rs.getInt(7)),
                tenantId.getValue(), Date.valueOf(from));
        return new Report(measure(tenantId.getValue(), today), CsUsageRules.byMonth(pts));
    }

    private int one(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
