package za.co.handyflow.platform.contracting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.contracting.domain.model.ContractFeatureRules.Feature;
import za.co.handyflow.platform.shared.TenantId;

import java.util.EnumMap;
import java.util.Map;

/**
 * Optional contract features, on by default. A row in contract_feature_overrides (set by whoever runs the platform, not by the
 * organisation) switches one off for one organisation. Tying this to subscription plans waits for the pricing decision.
 * If the table cannot be read the feature stays on: a fault here must not lock people out of their contracts.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ContractFeatures {

    private final JdbcTemplate jdbc;

    public Map<Feature, Boolean> all(TenantId tenantId) {
        Map<Feature, Boolean> out = new EnumMap<>(Feature.class);
        for (Feature f : Feature.values()) out.put(f, true);
        try {
            jdbc.query("SELECT feature, enabled FROM contract_feature_overrides WHERE tenant_id = ?", rs -> {
                try { out.put(Feature.valueOf(rs.getString(1)), rs.getBoolean(2)); } catch (IllegalArgumentException ignored) { /* a retired feature name */ }
            }, tenantId.getValue());
        } catch (RuntimeException e) {
            log.warn("Contract feature switches could not be read for tenant {}: {}", tenantId, e.getMessage());
        }
        return out;
    }

    public boolean enabled(TenantId tenantId, Feature feature) {
        return all(tenantId).getOrDefault(feature, true);
    }
}
