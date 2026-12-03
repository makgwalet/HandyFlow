package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/** Suggested client risk ratings from existing data. Read-only: it never changes a rating. */
@Service
@RequiredArgsConstructor
public class ClientRiskService {

    /** ruleVersion null means the built-in default weights, which are not approved. */
    public record Assessment(UUID clientId, String clientName, String entityType, String currentRating, String suggestedRating,
                             int score, List<ClientRiskRules.Factor> factors, boolean worthReview, Integer ruleVersion, boolean rulesApproved) {}

    /** A recorded assessment, kept as it was. outOfDate: the rules in force now are not the ones it used. */
    public record Recorded(UUID id, int score, String suggested, String ratingThen, Integer ruleVersion, boolean rulesApproved,
                           List<String> factors, java.time.Instant recordedAt, boolean outOfDate) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;
    private final RiskRuleService riskRules;

    /** Without profile facts (PEP, country), for callers who may not see them. */
    @Transactional(readOnly = true)
    public List<Assessment> all(TenantId tenantId, LocalDate today) { return all(tenantId, today, false); }

    /** Every visible active client's assessment. Profile facts (PEP, country) count only when the caller may see them. */
    @Transactional(readOnly = true)
    public List<Assessment> all(TenantId tenantId, LocalDate today, boolean includeProfile) {
        UUID t = tenantId.getValue();
        RiskRuleService.Active rules = riskRules.active(t, today);
        Map<UUID, ClientRiskRules.ProfileFacts> facts = new HashMap<>();
        if (includeProfile) {
            Map<UUID, boolean[]> pep = new HashMap<>();
            jdbc.query("SELECT client_id, pep_status FROM acc_fica_person_checks WHERE tenant_id = ?", rs -> {
                boolean[] b = pep.computeIfAbsent(rs.getObject(1, UUID.class), k -> new boolean[2]);
                String st = rs.getString(2);
                if ("FOREIGN_PEP".equals(st)) b[0] = true;
                else if ("DOMESTIC_PEP".equals(st) || "FAMILY_OR_ASSOCIATE".equals(st)) b[1] = true;
            }, t);
            Map<UUID, String> country = new HashMap<>();
            jdbc.query("SELECT client_id, country_code FROM acc_fica_profiles WHERE tenant_id = ?", rs -> { country.put(rs.getObject(1, UUID.class), rs.getString(2)); }, t);
            Set<UUID> ids = new HashSet<>(pep.keySet()); ids.addAll(country.keySet());
            for (UUID id : ids) {
                boolean[] b = pep.getOrDefault(id, new boolean[2]);
                facts.put(id, new ClientRiskRules.ProfileFacts(b[0], b[1], country.get(id)));
            }
        }
        Map<UUID, Set<String>> verified = new HashMap<>();
        Map<UUID, Integer> expired = new HashMap<>();
        jdbc.query("""
                SELECT client_id, doc_type, verified, expiry_date FROM acc_fica_documents WHERE tenant_id = ?""", rs -> {
            UUID c = rs.getObject(1, UUID.class);
            if (rs.getBoolean(3)) verified.computeIfAbsent(c, k -> new HashSet<>()).add(rs.getString(2));
            Date exp = rs.getDate(4);
            if (exp != null && exp.toLocalDate().isBefore(today)) expired.merge(c, 1, Integer::sum);
        }, t);
        Map<UUID, Integer> overdue = new HashMap<>();
        jdbc.query("SELECT client_id, COUNT(*) FROM acc_tax_deadlines WHERE tenant_id = ? AND status IN ('PENDING', 'OVERDUE') AND adjusted_due_date < ? GROUP BY client_id",
                rs -> { overdue.put(rs.getObject(1, UUID.class), rs.getInt(2)); }, t, Date.valueOf(today));
        List<Assessment> out = new ArrayList<>();
        jdbc.query("""
                SELECT id, trading_name, entity_type, risk_rating, fica_completed,
                       COALESCE(tax_reference_number, '') <> '' AS has_tax,
                       (COALESCE(address_street, '') <> '' OR COALESCE(address_city, '') <> '') AS has_addr
                  FROM acc_clients WHERE tenant_id = ? AND active AND deleted_at IS NULL ORDER BY trading_name""", rs -> {
            UUID id = rs.getObject(1, UUID.class);
            var r = ClientRiskRules.assess(new ClientRiskRules.Input(rs.getString(3), rs.getBoolean(5), rs.getBoolean(6), rs.getBoolean(7),
                    verified.getOrDefault(id, Set.of()), expired.getOrDefault(id, 0), overdue.getOrDefault(id, 0)),
                    facts.getOrDefault(id, ClientRiskRules.ProfileFacts.NONE), rules.weights());
            out.add(new Assessment(id, rs.getString(2), rs.getString(3), rs.getString(4), r.suggested(), r.score(), r.factors(),
                    ClientRiskRules.worthReview(rs.getString(4), r.suggested()), rules.version(), rules.approved()));
        }, t);
        return access.visible(tenantId, out, Assessment::clientId);
    }

    @Transactional(readOnly = true)
    public Optional<Assessment> forClient(TenantId tenantId, UUID clientId, LocalDate today) { return forClient(tenantId, clientId, today, false); }

    @Transactional(readOnly = true)
    public Optional<Assessment> forClient(TenantId tenantId, UUID clientId, LocalDate today, boolean includeProfile) {
        access.require(tenantId, clientId);
        return all(tenantId, today, includeProfile).stream().filter(a -> a.clientId().equals(clientId)).findFirst();
    }

    /** Records today's assessment as it stands, with the rule version used. Append-only; never changes the client's rating. */
    @Transactional
    public Recorded record(TenantId tenantId, UUID clientId, UUID by, LocalDate today) {
        Assessment a = forClient(tenantId, clientId, today, true).orElseThrow(() -> new za.co.handyflow.platform.shared.ResourceNotFoundException("Client", clientId.toString()));
        StringBuilder fb = new StringBuilder();
        for (ClientRiskRules.Factor f : a.factors()) { if (fb.length() > 0) fb.append('\n'); fb.append(f.text()).append(" (").append(f.points()).append(')'); }
        String factors = fb.toString();
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO acc_risk_assessments (id, tenant_id, client_id, score, suggested, rating_then, rule_version, rules_approved, factors, recorded_by) VALUES (?,?,?,?,?,?,?,?,?,?)",
                id, tenantId.getValue(), clientId, a.score(), a.suggestedRating(), a.currentRating(), a.ruleVersion(), a.rulesApproved(), factors, by);
        return history(tenantId, clientId, today).stream().filter(r -> r.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional(readOnly = true)
    public List<Recorded> history(TenantId tenantId, UUID clientId, LocalDate today) {
        access.require(tenantId, clientId);
        Integer now = riskRules.active(tenantId.getValue(), today).version();
        return jdbc.query("""
                SELECT id, score, suggested, rating_then, rule_version, rules_approved, factors, recorded_at FROM acc_risk_assessments
                 WHERE tenant_id = ? AND client_id = ? ORDER BY recorded_at DESC LIMIT 50""",
                (rs, i) -> {
                    Integer v = rs.getObject(5) == null ? null : rs.getInt(5);
                    boolean approved = rs.getBoolean(6);
                    String f = rs.getString(7);
                    return new Recorded(rs.getObject(1, UUID.class), rs.getInt(2), rs.getString(3), rs.getString(4), v, approved,
                            f == null || f.isBlank() ? List.of() : List.of(f.split("\n")), rs.getTimestamp(8).toInstant(), RiskRuleRules.outOfDate(v, approved, now));
                }, tenantId.getValue(), clientId);
    }
}
