package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

/**
 * Hands out the next POS sale / refund sequence number for a tenant (audit F-02).
 * <p>
 * Before: "highest existing number + 1", so two sales at the same moment read the same highest number and the
 * second failed on the unique transaction-number index (a server error). Now one counter row per tenant is
 * advanced by a single atomic statement. A second request waits for the first to commit, then gets the next
 * number. The increment is part of the sale's own transaction, so a sale that fails and rolls back does not
 * leave a gap.
 * <p>
 * The first call for a tenant starts after the highest number already used, so existing numbers are never reused.
 * Sale and refund numbers share one sequence, as they did before.
 */
@Component
@RequiredArgsConstructor
public class PosNumberAllocator {

    private final JdbcTemplate jdbc;

    @Transactional
    public int next(TenantId tenantId, int highestExisting) {
        Integer v = jdbc.queryForObject(
                "INSERT INTO pos_number_counters (tenant_id, last_value) VALUES (?, ?) "
              + "ON CONFLICT (tenant_id) DO UPDATE "
              + "SET last_value = GREATEST(pos_number_counters.last_value, ?) + 1 "
              + "RETURNING last_value",
                Integer.class, tenantId.getValue(), highestExisting + 1, highestExisting);
        return v == null ? highestExisting + 1 : v;
    }
}
