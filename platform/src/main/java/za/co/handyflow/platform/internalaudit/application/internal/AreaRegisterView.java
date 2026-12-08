package za.co.handyflow.platform.internalaudit.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Reads the risk register once per tenant and summarises it per audit area (V1130, patch 0395): the open-risk count and the highest rating
 * (residual when recorded, otherwise inherent). Advice only; see {@link AreaRegisterRules}.
 */
@Component
@RequiredArgsConstructor
public class AreaRegisterView {
    public record Summary(String rating, int openRisks) {
        public static final Summary NONE = new Summary(null, 0);
    }

    private final JdbcTemplate jdbc;

    public Map<UUID, Summary> byArea(UUID tenant) {
        Map<UUID, Summary> out = new HashMap<>();
        jdbc.query("""
                SELECT universe_entry_id, COUNT(*), MAX(COALESCE(residual_likelihood * residual_impact, likelihood * impact))
                FROM audit_risks
                WHERE tenant_id = ? AND universe_entry_id IS NOT NULL AND status = 'OPEN'
                GROUP BY universe_entry_id
                """, rs -> {
            out.put((UUID) rs.getObject(1), new Summary(RiskRegisterRules.rating(rs.getInt(3)), rs.getInt(2)));
        }, tenant);
        return out;
    }
}
