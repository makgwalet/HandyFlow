package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.InsurableAssetSource;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Fleet's vehicles, for Insurance's "which of our assets have cover" views. Vehicles that were sold, written off or retired are left out. */
@Component
@RequiredArgsConstructor
class FleetInsurableAssetSource implements InsurableAssetSource {

    private static final String SELECT = """
            SELECT id, registration, make, model, year, purchase_date FROM fleet_vehicles
            WHERE tenant_id = ? AND deleted_at IS NULL AND lifecycle_status IN ('ACQUIRED','ACTIVE','STOLEN','MISSING')
            """;
    private final JdbcTemplate jdbc;

    @Override public String moduleKey() { return "fleet"; }
    @Override public String moduleName() { return "Fleet"; }
    @Override public String assetType() { return "VEHICLE"; }

    private final RowMapper<Asset> mapper = (rs, i) -> {
        String name = String.join(" ", java.util.stream.Stream.of(rs.getString("make"), rs.getString("model"), rs.getObject("year") == null ? null : String.valueOf(rs.getInt("year")))
                .filter(s -> s != null && !s.isBlank()).toList());
        return new Asset("fleet", rs.getObject("id", UUID.class), name, rs.getString("registration"), "VEHICLE", rs.getObject("purchase_date", LocalDate.class));
    };

    @Override
    public List<Asset> assets(TenantId tenantId) {
        return jdbc.query(SELECT + " ORDER BY registration", mapper, tenantId.getValue());
    }

    @Override
    public Optional<Asset> find(TenantId tenantId, UUID assetId) {
        return jdbc.query(SELECT + " AND id = ?", mapper, tenantId.getValue(), assetId).stream().findFirst();
    }
}
