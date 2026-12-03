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

    public record Assessment(UUID clientId, String clientName, String entityType, String currentRating, String suggestedRating,
                             int score, List<ClientRiskRules.Factor> factors, boolean worthReview) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;

    /** Every visible active client's assessment. */
    @Transactional(readOnly = true)
    public List<Assessment> all(TenantId tenantId, LocalDate today) {
        UUID t = tenantId.getValue();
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
                    verified.getOrDefault(id, Set.of()), expired.getOrDefault(id, 0), overdue.getOrDefault(id, 0)));
            out.add(new Assessment(id, rs.getString(2), rs.getString(3), rs.getString(4), r.suggested(), r.score(), r.factors(),
                    ClientRiskRules.worthReview(rs.getString(4), r.suggested())));
        }, t);
        return access.visible(tenantId, out, Assessment::clientId);
    }

    @Transactional(readOnly = true)
    public Optional<Assessment> forClient(TenantId tenantId, UUID clientId, LocalDate today) {
        access.require(tenantId, clientId);
        return all(tenantId, today).stream().filter(a -> a.clientId().equals(clientId)).findFirst();
    }
}
