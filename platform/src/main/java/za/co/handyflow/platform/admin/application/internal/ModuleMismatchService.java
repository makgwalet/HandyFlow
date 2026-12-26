package za.co.handyflow.platform.admin.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.domain.model.AdminAuditLog;
import za.co.handyflow.platform.admin.domain.repository.AdminAuditLogRepository;
import za.co.handyflow.platform.shared.EntitlementChanges;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The two records of module access can disagree: module_subscriptions still ACTIVE while tenant_modules says the module is cancelled, suspended,
 * out of trial or was never there. Before V1523 the company then kept a module it should not have; V1523 kept that access as legacy_access, so
 * nobody lost a module without a person deciding it. list() only reads; close() ends both records for the rows a person picked, and checks each
 * one again. A module that is ACTIVE without a module_subscriptions row is normal and not listed.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModuleMismatchService {

    /** Also in docs/billing/PRE_DEPLOY_REPORTS.sql, to run before this version is deployed. */
    static final String MISMATCH = """
            FROM module_subscriptions ms
            JOIN tenants t ON t.id = ms.tenant_id
            LEFT JOIN tenant_modules tm ON tm.tenant_id = ms.tenant_id AND LOWER(tm.module_key) = LOWER(ms.module_key)
            WHERE ms.status = 'ACTIVE'
              AND (tm.id IS NULL
                   OR (tm.status = 'TRIAL' AND (tm.trial_ends_at IS NULL OR tm.trial_ends_at <= NOW()))
                   OR tm.status IN ('CANCELLED', 'SUSPENDED', 'LEGACY'))
            """;

    static final String LIST_SQL = """
            SELECT ms.id, t.slug, t.name, ms.module_key, COALESCE(tm.status, 'NO RECORD') AS module_status,
                   tm.trial_ends_at, tm.access_until, tm.cancelled_at, ms.activated_at AS switched_on_at
            """ + MISMATCH + " ORDER BY t.slug, ms.module_key";

    static final String CLOSE_SQL = """
            UPDATE module_subscriptions SET status = 'CANCELLED', cancelled_at = NOW(), updated_at = NOW(), version = version + 1
             WHERE id = ? AND id IN (SELECT ms.id
            """ + MISMATCH + ")";

    /** The access V1523 kept because of the row being closed. */
    static final String END_LEGACY_SQL = """
            UPDATE tenant_modules tm SET legacy_access = FALSE, status = CASE WHEN tm.status = 'LEGACY' THEN 'CANCELLED' ELSE tm.status END, updated_at = NOW()
              FROM module_subscriptions ms
             WHERE ms.id = ? AND tm.tenant_id = ms.tenant_id AND LOWER(tm.module_key) = LOWER(ms.module_key) AND tm.legacy_access
            """;

    private final JdbcTemplate jdbc;
    private final AdminAuditLogRepository audit;

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list() {
        return jdbc.queryForList(LIST_SQL);
    }

    /** Returns how many were closed; a row that no longer disagrees is left alone. */
    @Transactional
    public int close(List<UUID> ids, String reason, UUID adminId, String adminEmail, String ip) {
        if (ids == null || ids.isEmpty()) throw new HandyFlowException("Pick at least one row from the report", HttpStatus.BAD_REQUEST, "NOTHING_PICKED");
        int closed = 0;
        for (UUID id : ids) {
            List<UUID> tenant = jdbc.queryForList("SELECT tenant_id FROM module_subscriptions WHERE id = ?", UUID.class, id);
            if (jdbc.update(CLOSE_SQL, id) == 0) continue;
            closed++;
            jdbc.update(END_LEGACY_SQL, id);
            EntitlementChanges.of(tenant.get(0));
            jdbc.update("UPDATE tenants SET token_version = token_version + 1 WHERE id = ?", tenant.get(0));
            audit.save(AdminAuditLog.create(adminId, adminEmail, "CLOSE_MODULE_MISMATCH", "MODULE", id.toString(),
                    tenant.get(0).toString(), AdminAuthService.json(Map.of("reason", reason.strip())), ip));
        }
        log.info("Admin {} closed {} of {} disagreeing module records", adminId, closed, ids.size());
        return closed;
    }
}
