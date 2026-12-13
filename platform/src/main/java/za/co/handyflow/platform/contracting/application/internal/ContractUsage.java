package za.co.handyflow.platform.contracting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.contracting.domain.model.ContractUsageRules;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Counts what each organisation uses. Counting never breaks the work being counted: it runs after the commit and swallows its own failures. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContractUsage {

    private final JdbcTemplate jdbc;

    public void record(TenantId tenantId, String metric, long quantity) {
        if (quantity <= 0) return;
        LocalDate period = ContractUsageRules.period(Instant.now());
        AfterCommit.run(() -> {
            try {
                jdbc.update("INSERT INTO contract_usage (tenant_id, period, metric, quantity) VALUES (?, ?, ?, ?) "
                        + "ON CONFLICT (tenant_id, period, metric) DO UPDATE SET quantity = contract_usage.quantity + EXCLUDED.quantity",
                        tenantId.getValue(), period, metric, quantity);
            } catch (RuntimeException e) {
                log.warn("Could not count {} for tenant {}: {}", metric, tenantId, e.getMessage());
            }
        });
    }

    /** Month (first day) to metric to count, newest month first, for the last {@code months} months. */
    public Map<LocalDate, Map<String, Long>> recent(TenantId tenantId, int months) {
        LocalDate from = ContractUsageRules.period(Instant.now()).minusMonths(Math.max(1, Math.min(months, 36)) - 1L);
        List<Object[]> rows = jdbc.query("SELECT period, metric, quantity FROM contract_usage WHERE tenant_id = ? AND period >= ? ORDER BY period DESC, metric",
                (rs, i) -> new Object[]{rs.getDate(1).toLocalDate(), rs.getString(2), rs.getLong(3)}, tenantId.getValue(), from);
        Map<LocalDate, Map<String, Long>> out = new LinkedHashMap<>();
        for (Object[] r : rows) out.computeIfAbsent((LocalDate) r[0], k -> new LinkedHashMap<>()).put((String) r[1], (Long) r[2]);
        return out;
    }
}
