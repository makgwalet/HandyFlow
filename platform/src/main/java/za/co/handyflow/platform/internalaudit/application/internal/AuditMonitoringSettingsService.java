package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.MonitoringSettingsRules.Settings;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.*;

/** Reads and saves the company's continuous-monitoring settings (V1143). */
@Service
@RequiredArgsConstructor
public class AuditMonitoringSettingsService {
    public record RuleView(String code, String description, boolean enabled) {}
    public record View(Settings saved, BigDecimal builtInThreshold, int builtInBackdatedDays, int builtInDuplicateWindowDays, int builtInLookbackDays, List<RuleView> rules) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    /** Used by the scan. Settings that were never saved give {@link Settings#none()}. */
    @Transactional(readOnly = true)
    public Settings saved(TenantId tenant) {
        return jdbc.query("SELECT threshold, backdated_days, duplicate_window_days, lookback_days, disabled_rules FROM audit_monitoring_settings WHERE tenant_id = ?",
                (rs, i) -> new Settings(rs.getBigDecimal(1), (Integer) rs.getObject(2), (Integer) rs.getObject(3), (Integer) rs.getObject(4), MonitoringSettingsRules.split(rs.getString(5))), tenant.getValue())
                .stream().findFirst().orElse(Settings.none());
    }

    @Transactional(readOnly = true)
    public View view(TenantId tenant) {
        Settings s = saved(tenant);
        var d = MonitoringRules.Params.defaults();
        List<RuleView> rules = new ArrayList<>();
        MonitoringSettingsRules.RULES.forEach((k, v) -> rules.add(new RuleView(k, v, !s.disabledRules().contains(k))));
        return new View(s, d.threshold(), d.backdatedDays(), d.duplicateWindowDays(), AuditMonitoringService.DEFAULT_LOOKBACK, rules);
    }

    /** Replaces the saved settings. A null value goes back to the built-in one. */
    @Transactional
    public View save(TenantId tenant, Settings next, UUID by) {
        String problem = MonitoringSettingsRules.problem(next);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, MonitoringSettingsRules.INVALID_CODE);
        Settings before = saved(tenant);
        jdbc.update("INSERT INTO audit_monitoring_settings (tenant_id, threshold, backdated_days, duplicate_window_days, lookback_days, disabled_rules, updated_by, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, now()) "
                + "ON CONFLICT (tenant_id) DO UPDATE SET threshold = EXCLUDED.threshold, backdated_days = EXCLUDED.backdated_days, duplicate_window_days = EXCLUDED.duplicate_window_days, "
                + "lookback_days = EXCLUDED.lookback_days, disabled_rules = EXCLUDED.disabled_rules, updated_by = EXCLUDED.updated_by, updated_at = now()",
                tenant.getValue(), next.threshold(), next.backdatedDays(), next.duplicateWindowDays(), next.lookbackDays(), MonitoringSettingsRules.join(next.disabledRules()), by);
        trail.record(tenant, "AUDIT_MONITORING_SETTINGS_CHANGED", "AUDIT_MONITORING", tenant.getValue(), describe(before), describe(next));
        return view(tenant);
    }

    private static Map<String, String> describe(Settings s) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("threshold", String.valueOf(s.threshold())); m.put("backdatedDays", String.valueOf(s.backdatedDays()));
        m.put("duplicateWindowDays", String.valueOf(s.duplicateWindowDays())); m.put("lookbackDays", String.valueOf(s.lookbackDays()));
        m.put("disabledRules", MonitoringSettingsRules.join(s.disabledRules()));
        return m;
    }
}
