package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accountant.application.internal.ClientRiskRules.Weights;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

/**
 * Versioned client-risk rules. Until a set is approved, suggestions use the built-in default weights and say so.
 * Nothing can be approved until a compliance officer is named.
 */
@Service
@RequiredArgsConstructor
public class RiskRuleService {

    public record Event(String action, String note, UUID actedBy, Instant actedAt) {}
    public record RuleSet(UUID id, int version, String status, LocalDate effectiveFrom, String summary, Map<String, Integer> points, int mediumFrom,
                          int highFrom, List<String> highRiskCountries, UUID createdBy, String officerName, LocalDate approvedOn, String rejectReason,
                          boolean inForce, List<Event> history) {}
    public record Officer(String name, String appointmentRef, UUID userId, Instant namedAt) {}
    public record Overview(String state, Officer officer, boolean canApprove, Map<String, Integer> defaultPoints, int defaultMediumFrom, int defaultHighFrom,
                           List<String> factorKeys, List<RuleSet> sets) {}
    /** What the suggestions are using right now. version null = built-in defaults, which are not approved. */
    public record Active(Weights weights, Integer version, boolean approved) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Overview overview(TenantId tenantId, LocalDate today) {
        UUID t = tenantId.getValue();
        List<RuleSet> sets = load(t, today);
        Officer o = officer(t);
        return new Overview(RiskRuleRules.state(sets.stream().map(RiskRuleService::asSet).toList(), today), o, o != null && o.name() != null && !o.name().isBlank(),
                ClientRiskRules.DEFAULTS.points(), ClientRiskRules.MEDIUM_FROM, ClientRiskRules.HIGH_FROM, ClientRiskRules.KEYS, sets);
    }

    /** The weights to use on a date: the approved set in force, else the built-in defaults. */
    @Transactional(readOnly = true)
    public Active active(UUID t, LocalDate today) {
        RuleSet r = load(t, today).stream().filter(RuleSet::inForce).findFirst().orElse(null);
        if (r == null) return new Active(ClientRiskRules.DEFAULTS, null, false);
        return new Active(new Weights(r.points(), r.mediumFrom(), r.highFrom(), new HashSet<>(r.highRiskCountries())), r.version(), true);
    }

    @Transactional
    public Officer nameOfficer(TenantId tenantId, String name, String appointmentRef, UUID officerUserId, UUID by) {
        String problem = RiskRuleRules.officerProblem(name, appointmentRef);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_OFFICER");
        UUID t = tenantId.getValue();
        jdbc.update("""
                INSERT INTO acc_risk_settings (tenant_id, officer_name, officer_user_id, appointment_ref, named_by, named_at) VALUES (?, ?, ?, ?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET officer_name = EXCLUDED.officer_name, officer_user_id = EXCLUDED.officer_user_id,
                    appointment_ref = EXCLUDED.appointment_ref, named_by = EXCLUDED.named_by, named_at = now()""",
                t, name.trim(), officerUserId, appointmentRef == null || appointmentRef.isBlank() ? null : appointmentRef.trim(), by);
        return officer(t);
    }

    @Transactional
    public RuleSet propose(TenantId tenantId, LocalDate effectiveFrom, String summary, Map<String, Integer> points, Integer mediumFrom, Integer highFrom, String countries, UUID by, LocalDate today) {
        String problem = RiskRuleRules.proposeProblem(effectiveFrom, summary, points, mediumFrom, highFrom, countries);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_RISK_RULES");
        UUID t = tenantId.getValue();
        Integer v = jdbc.queryForObject("SELECT COALESCE(MAX(version), 0) + 1 FROM acc_risk_rule_sets WHERE tenant_id = ?", Integer.class, t);
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO acc_risk_rule_sets (id, tenant_id, version, effective_from, summary, medium_from, high_from, high_risk_countries, created_by) VALUES (?,?,?,?,?,?,?,?,?)",
                id, t, v, Date.valueOf(effectiveFrom), summary.trim(), mediumFrom, highFrom, RiskRuleRules.countriesText(RiskRuleRules.parseCountries(countries)), by);
        for (String k : ClientRiskRules.KEYS) jdbc.update("INSERT INTO acc_risk_rule_weights (rule_set_id, factor_key, points) VALUES (?,?,?)", id, k, points.get(k));
        event(t, id, "PROPOSED", null, by);
        return get(t, id, today);
    }

    @Transactional
    public RuleSet submit(TenantId tenantId, UUID id, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        RuleSet s = get(t, id, today);
        if (!"DRAFT".equals(s.status())) throw new HandyFlowException("Only a draft can be submitted for approval.", HttpStatus.CONFLICT, "BAD_STATE");
        jdbc.update("UPDATE acc_risk_rule_sets SET status = 'SUBMITTED', submitted_at = now() WHERE id = ? AND tenant_id = ?", id, t);
        event(t, id, "SUBMITTED", null, by);
        return get(t, id, today);
    }

    @Transactional
    public RuleSet approve(TenantId tenantId, UUID id, LocalDate approvedOn, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        RuleSet s = get(t, id, today);
        Officer o = officer(t);
        String problem = RiskRuleRules.approvalProblem(s.status(), o == null ? null : o.name(), o == null ? null : o.userId(), s.createdBy(), by, approvedOn, today);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "BAD_APPROVAL");
        jdbc.update("UPDATE acc_risk_rule_sets SET status = 'APPROVED', officer_name = ?, approved_on = ?, decided_by = ?, decided_at = now() WHERE id = ? AND tenant_id = ?",
                o.name(), Date.valueOf(approvedOn), by, id, t);
        event(t, id, "APPROVED", o.name(), by);
        return get(t, id, today);
    }

    @Transactional
    public RuleSet reject(TenantId tenantId, UUID id, String reason, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        RuleSet s = get(t, id, today);
        if (!"SUBMITTED".equals(s.status())) throw new HandyFlowException("Only a submitted rule set can be rejected.", HttpStatus.CONFLICT, "BAD_STATE");
        if (reason == null || reason.isBlank()) throw new HandyFlowException("Give the reason the rules were rejected.", HttpStatus.BAD_REQUEST, "REASON_REQUIRED");
        jdbc.update("UPDATE acc_risk_rule_sets SET status = 'REJECTED', reject_reason = ?, decided_by = ?, decided_at = now() WHERE id = ? AND tenant_id = ?", reason.trim(), by, id, t);
        event(t, id, "REJECTED", reason.trim(), by);
        return get(t, id, today);
    }

    private Officer officer(UUID t) {
        return jdbc.query("SELECT officer_name, appointment_ref, officer_user_id, named_at FROM acc_risk_settings WHERE tenant_id = ?",
                rs -> rs.next() ? new Officer(rs.getString(1), rs.getString(2), rs.getObject(3, UUID.class), rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()) : null, t);
    }

    private static RiskRuleRules.Set_ asSet(RuleSet r) { return new RiskRuleRules.Set_(r.id(), r.version(), r.status(), r.effectiveFrom()); }

    private RuleSet get(UUID tenant, UUID id, LocalDate today) {
        return load(tenant, today).stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("Risk rule set", id.toString()));
    }

    private List<RuleSet> load(UUID tenant, LocalDate today) {
        Map<UUID, List<Event>> events = new HashMap<>();
        jdbc.query("SELECT rule_set_id, action, note, acted_by, acted_at FROM acc_risk_rule_events WHERE tenant_id = ? ORDER BY acted_at", rs -> {
            events.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new Event(rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getTimestamp(5).toInstant()));
        }, tenant);
        Map<UUID, Map<String, Integer>> weights = new HashMap<>();
        jdbc.query("SELECT w.rule_set_id, w.factor_key, w.points FROM acc_risk_rule_weights w JOIN acc_risk_rule_sets s ON s.id = w.rule_set_id WHERE s.tenant_id = ?", rs -> {
            weights.computeIfAbsent(rs.getObject(1, UUID.class), k -> new LinkedHashMap<>()).put(rs.getString(2), rs.getInt(3));
        }, tenant);
        List<RuleSet> raw = new ArrayList<>();
        jdbc.query("""
                SELECT id, version, status, effective_from, summary, medium_from, high_from, high_risk_countries, created_by, officer_name, approved_on, reject_reason
                  FROM acc_risk_rule_sets WHERE tenant_id = ? ORDER BY version DESC""", rs -> {
            UUID id = rs.getObject(1, UUID.class);
            Date ap = rs.getDate(11);
            raw.add(new RuleSet(id, rs.getInt(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getString(5), weights.getOrDefault(id, Map.of()), rs.getInt(6), rs.getInt(7),
                    new ArrayList<>(RiskRuleRules.parseCountries(rs.getString(8)) == null ? Set.of() : RiskRuleRules.parseCountries(rs.getString(8))),
                    rs.getObject(9, UUID.class), rs.getString(10), ap == null ? null : ap.toLocalDate(), rs.getString(12), false, events.getOrDefault(id, List.of())));
        }, tenant);
        var active = RiskRuleRules.activeOn(raw.stream().map(RiskRuleService::asSet).toList(), today);
        return raw.stream().map(r -> new RuleSet(r.id(), r.version(), r.status(), r.effectiveFrom(), r.summary(), r.points(), r.mediumFrom(), r.highFrom(), r.highRiskCountries(),
                r.createdBy(), r.officerName(), r.approvedOn(), r.rejectReason(), active != null && r.id().equals(active.id()), r.history())).toList();
    }

    private void event(UUID tenant, UUID id, String action, String note, UUID by) {
        jdbc.update("INSERT INTO acc_risk_rule_events (tenant_id, rule_set_id, action, note, acted_by) VALUES (?,?,?,?,?)", tenant, id, action, note, by);
    }
}
