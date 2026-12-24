package za.co.handyflow.platform.clinic.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** The practice's own switch for AI help with lab results. Off unless a practice administrator turns it on. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClinicAiSettingsService {

    private final JdbcTemplate jdbc;

    public record Settings(boolean labAiEnabled) {}

    @Transactional(readOnly = true)
    public boolean labAiEnabled(UUID tenant) {
        List<Boolean> v = jdbc.query("SELECT lab_ai_enabled FROM clinic_ai_settings WHERE tenant_id = ?", (rs, i) -> rs.getBoolean(1), tenant);
        return !v.isEmpty() && v.get(0);
    }

    @Transactional(readOnly = true)
    public Settings get(UUID tenant) { return new Settings(labAiEnabled(tenant)); }

    @Transactional
    public Settings setLabAi(UUID tenant, boolean enabled, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        jdbc.update("""
                INSERT INTO clinic_ai_settings (tenant_id, lab_ai_enabled, updated_by, updated_at) VALUES (?, ?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET lab_ai_enabled = EXCLUDED.lab_ai_enabled, updated_by = EXCLUDED.updated_by, updated_at = now()""",
                tenant, enabled, actor);
        audit(tenant, actor, enabled ? "CLINIC_LAB_AI_ENABLED" : "CLINIC_LAB_AI_DISABLED", tenant, "{\"labAiEnabled\":" + enabled + "}");
        log.info("[Clinic] lab AI {} tenant={} by={}", enabled ? "enabled" : "disabled", tenant, actor);
        return new Settings(enabled);
    }

    /** Records that a lab interpretation was sent out and saved. Names the result only, never its contents. */
    @Transactional
    public void auditInterpreted(UUID tenant, UUID actor, UUID resultId) {
        audit(tenant, actor, "CLINIC_LAB_AI_INTERPRETED", resultId, "{}");
    }

    private void audit(UUID tenant, UUID actor, String action, UUID itemId, String json) {
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, actor_name, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, ?, ?, 'CLINIC_AI', ?, ?::jsonb)",
                tenant, actor, name, action, itemId, json);
    }
}
