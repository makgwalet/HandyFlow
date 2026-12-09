package za.co.handyflow.platform.bookkeeping.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Per-business Bookkeeping switches. Everything is OFF until an administrator turns it on. */
@Service
@RequiredArgsConstructor
public class BkSettingsService {

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    public record Settings(String journalSeparation) {}

    @Transactional(readOnly = true)
    public Settings get(TenantId tenantId) {
        List<String> r = jdbc.queryForList("SELECT journal_separation FROM bk_settings WHERE tenant_id = ?", String.class, tenantId.getValue());
        return new Settings(r.isEmpty() ? "OFF" : r.get(0));
    }

    @Transactional(readOnly = true)
    public boolean journalSeparationOn(TenantId tenantId) {
        return "ON".equals(get(tenantId).journalSeparation());
    }

    @Transactional
    public Settings setJournalSeparation(TenantId tenantId, String mode, UUID by) {
        if (!"ON".equals(mode) && !"OFF".equals(mode)) {
            throw new HandyFlowException("Journal separation must be ON or OFF", HttpStatus.BAD_REQUEST, "INVALID_SETTING");
        }
        String was = get(tenantId).journalSeparation();
        jdbc.update("""
                INSERT INTO bk_settings (tenant_id, journal_separation, updated_by, updated_at) VALUES (?, ?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET journal_separation = EXCLUDED.journal_separation,
                    updated_by = EXCLUDED.updated_by, updated_at = now()""", tenantId.getValue(), mode, by);
        trail.record(tenantId, "BK_JOURNAL_SEPARATION_CHANGED", "BK_SETTINGS", tenantId.getValue(), Map.of("journalSeparation", was),
                Map.of("journalSeparation", mode));
        return new Settings(mode);
    }
}
