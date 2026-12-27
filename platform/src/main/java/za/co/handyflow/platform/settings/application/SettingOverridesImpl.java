package za.co.handyflow.platform.settings.application;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.settings.application.SettingPlaces.At;
import za.co.handyflow.platform.shared.ScopeFilter;
import za.co.handyflow.platform.shared.SettingDefinition.Place;
import za.co.handyflow.platform.shared.SettingOverrides;
import za.co.handyflow.platform.shared.TenantId;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class SettingOverridesImpl implements SettingOverrides {

    private final JdbcTemplate jdbc;
    private final SettingPlaces places;
    private final SettingStore store;
    private final SettingsRegistry registry;

    @Override
    public Map<String, Object> of(TenantId tenant, ScopeFilter.Source source, UUID record, String... keys) {
        if (record == null) return Map.of();
        // Nearly every company stops here, after one look at a small index.
        if (jdbc.queryForList("SELECT 1 FROM setting_versions WHERE tenant_id = ? AND setting_key = ANY (string_to_array(?, ',')) AND (entity_id IS NOT NULL OR unit_id IS NOT NULL) LIMIT 1", Integer.class,
                tenant.getValue(), String.join(",", keys)).isEmpty()) return Map.of();
        List<UUID> unit = jdbc.queryForList("SELECT org_unit_id FROM org_unit_sources WHERE tenant_id = ? AND source = ? AND source_id = ?", UUID.class, tenant.getValue(), source.name(), record);
        if (unit.isEmpty()) return Map.of();
        List<At> above = places.above(tenant, new At(Place.UNIT, unit.get(0), null));
        List<SettingStore.Line> lines = store.now(tenant, List.of(keys), above);
        Map<String, Object> out = new HashMap<>();
        for (String key : keys) {
            var entry = registry.find(key).orElseThrow(() -> new IllegalStateException("No such setting: " + key));
            nearest(entry, above, lines).ifPresent(n -> out.put(key, n.value()));
        }
        return out;
    }

    record Nearest(At at, Object value) {}

    /** A line that says "reset" is as if there were none, so the search goes on above it. */
    static java.util.Optional<Nearest> nearest(SettingsRegistry.Entry e, List<At> above, List<SettingStore.Line> lines) {
        for (At a : above) for (SettingStore.Line l : lines) {
            if (!l.key().equals(e.setting().key()) || !l.isAt(a) || l.kind().equals("RESET")) continue;
            var value = SettingsRegistry.typed(e, l);
            if (value.isPresent()) return java.util.Optional.of(new Nearest(a, value.get()[0]));
        }
        return java.util.Optional.empty();
    }
}
