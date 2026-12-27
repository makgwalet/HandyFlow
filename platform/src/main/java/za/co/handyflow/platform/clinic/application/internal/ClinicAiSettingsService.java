package za.co.handyflow.platform.clinic.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.AiGateway;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/** The practice's own switch for AI help with lab results: the same switch as on the company's privacy page (ai_feature_settings, V1537). Off unless a practice administrator turns it on. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClinicAiSettingsService {

    private final JdbcTemplate jdbc;
    private final AiGateway ai;

    public record Settings(boolean labAiEnabled) {}

    @Transactional(readOnly = true)
    public boolean labAiEnabled(UUID tenant) {
        return ai.on(TenantId.of(tenant), ClinicAiInterpretationService.FEATURE);
    }

    @Transactional(readOnly = true)
    public Settings get(UUID tenant) { return new Settings(labAiEnabled(tenant)); }

    @Transactional
    public Settings setLabAi(UUID tenant, boolean enabled, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");
        String name = null;
        try { name = za.co.handyflow.platform.shared.TenantContext.getCurrentUserName(); } catch (RuntimeException ignored) { /* no named user */ }
        ai.turn(TenantId.of(tenant), ClinicAiInterpretationService.FEATURE, enabled, actor, name);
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
