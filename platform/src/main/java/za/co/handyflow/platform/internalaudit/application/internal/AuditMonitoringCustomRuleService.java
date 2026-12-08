package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.internalaudit.application.internal.CustomMonitoringRules.Rule;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.*;

/** The company's own monitoring rules (V1147). They are read by the scan and filed as alerts like the built-in rules. */
@Service
@RequiredArgsConstructor
public class AuditMonitoringCustomRuleService {
    public record RuleView(UUID id, String code, String name, String source, BigDecimal minAmount, BigDecimal maxAmount, String textContains, boolean weekendOnly, boolean manualOnly,
                           String severity, boolean enabled, String conditions) {}

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    private static final String SELECT = "SELECT id, name, source, min_amount, max_amount, text_contains, weekend_only, manual_only, severity, enabled FROM audit_monitoring_custom_rules ";

    private static RuleView view(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        Rule r = rule(rs);
        return new RuleView(r.id(), CustomMonitoringRules.code(r.id()), r.name(), r.source(), r.minAmount(), r.maxAmount(), r.textContains(), r.weekendOnly(), r.manualOnly(), r.severity(), rs.getBoolean(10), CustomMonitoringRules.describe(r));
    }

    private static Rule rule(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new Rule((UUID) rs.getObject(1), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getString(6), rs.getBoolean(7), rs.getBoolean(8), rs.getString(9));
    }

    private static String clean(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static void bad(String problem) { if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, CustomMonitoringRules.INVALID_CODE); }

    @Transactional(readOnly = true)
    public List<RuleView> list(TenantId tenant) { return jdbc.query(SELECT + "WHERE tenant_id = ? ORDER BY created_at", AuditMonitoringCustomRuleService::view, tenant.getValue()); }

    /** The rules a scan should run. */
    @Transactional(readOnly = true)
    public List<Rule> enabled(TenantId tenant) { return jdbc.query(SELECT + "WHERE tenant_id = ? AND enabled ORDER BY created_at", (rs, i) -> rule(rs), tenant.getValue()); }

    @Transactional
    public List<RuleView> create(TenantId tenant, String name, String source, BigDecimal min, BigDecimal max, String text, boolean weekendOnly, boolean manualOnly, String severity, UUID by) {
        bad(CustomMonitoringRules.problem(name, source, min, max, text, weekendOnly, manualOnly, severity));
        int have = jdbc.queryForObject("SELECT count(*) FROM audit_monitoring_custom_rules WHERE tenant_id = ?", Integer.class, tenant.getValue());
        if (have >= CustomMonitoringRules.MAX_RULES) throw new HandyFlowException("A company can have up to " + CustomMonitoringRules.MAX_RULES + " rules of its own. Remove one first.", HttpStatus.CONFLICT, "CUSTOM_RULE_LIMIT");
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO audit_monitoring_custom_rules (id, tenant_id, name, source, min_amount, max_amount, text_contains, weekend_only, manual_only, severity, created_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                id, tenant.getValue(), name.trim(), source, min, max, clean(text), weekendOnly, manualOnly, severity, by);
        trail.record(tenant, "AUDIT_MONITOR_RULE_CREATED", "AUDIT_MONITOR_RULE", id, null, Map.of("name", name.trim(), "source", source, "severity", severity));
        return list(tenant);
    }

    @Transactional
    public List<RuleView> update(TenantId tenant, UUID id, String name, String source, BigDecimal min, BigDecimal max, String text, boolean weekendOnly, boolean manualOnly, String severity, boolean enabled, UUID by) {
        exists(tenant, id);
        bad(CustomMonitoringRules.problem(name, source, min, max, text, weekendOnly, manualOnly, severity));
        jdbc.update("UPDATE audit_monitoring_custom_rules SET name = ?, source = ?, min_amount = ?, max_amount = ?, text_contains = ?, weekend_only = ?, manual_only = ?, severity = ?, enabled = ?, updated_at = now() WHERE tenant_id = ? AND id = ?",
                name.trim(), source, min, max, clean(text), weekendOnly, manualOnly, severity, enabled, tenant.getValue(), id);
        trail.record(tenant, "AUDIT_MONITOR_RULE_CHANGED", "AUDIT_MONITOR_RULE", id, null, Map.of("name", name.trim(), "enabled", enabled));
        return list(tenant);
    }

    /** Alerts already raised by the rule are kept. */
    @Transactional
    public List<RuleView> delete(TenantId tenant, UUID id, UUID by) {
        exists(tenant, id);
        jdbc.update("DELETE FROM audit_monitoring_custom_rules WHERE tenant_id = ? AND id = ?", tenant.getValue(), id);
        trail.record(tenant, "AUDIT_MONITOR_RULE_REMOVED", "AUDIT_MONITOR_RULE", id, null, Map.of("by", String.valueOf(by)));
        return list(tenant);
    }

    private void exists(TenantId tenant, UUID id) {
        if (jdbc.queryForList("SELECT 1 FROM audit_monitoring_custom_rules WHERE tenant_id = ? AND id = ?", Integer.class, tenant.getValue(), id).isEmpty())
            throw new ResourceNotFoundException("AuditMonitoringCustomRule", id.toString());
    }

    /** Journals imported from a file, shaped for the company's own rules. They carry no creator or poster, so the built-in rules never see them. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<MonitoringRules.JournalIn> importedJournals(TenantId tenant, java.time.LocalDate from) {
        return jdbc.query("SELECT id, number, entry_date, amount, description, reference FROM audit_import_rows WHERE tenant_id = ? AND kind = 'JOURNAL' AND entry_date >= ?",
                (rs, i) -> new MonitoringRules.JournalIn((UUID) rs.getObject(1), rs.getString(2) == null ? "imported" : rs.getString(2), "POSTED", rs.getDate(3).toLocalDate(),
                        rs.getDate(3).toLocalDate().atTime(12, 0).atZone(MonitoringRules.SAST).toInstant(), rs.getString(5), rs.getString(6), "IMPORTED", "import", rs.getBigDecimal(4), null, null, null),
                tenant.getValue(), from);
    }

    /** Bank payments imported from a file; no account, which is also how an alert tells them apart. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public List<MonitoringRules.BankIn> importedBank(TenantId tenant, java.time.LocalDate from) {
        return jdbc.query("SELECT id, entry_date, entry_type, amount, description, reference FROM audit_import_rows WHERE tenant_id = ? AND kind = 'BANK' AND entry_date >= ?",
                (rs, i) -> new MonitoringRules.BankIn((UUID) rs.getObject(1), null, rs.getDate(2).toLocalDate(), rs.getString(3), rs.getBigDecimal(4), rs.getString(5), rs.getString(6)),
                tenant.getValue(), from);
    }
}
