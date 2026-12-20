package za.co.handyflow.platform.earthmoving.application.internal;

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

/** Earthmoving's machines, for Insurance's cover views. Retired and deleted machines are left out. */
@Component
@RequiredArgsConstructor
class EarthInsurableAssetSource implements InsurableAssetSource {

    private static final String SELECT = """
            SELECT id, name, registration, serial_number, purchase_date FROM earthmoving_assets
            WHERE tenant_id = ? AND deleted_at IS NULL AND status <> 'RETIRED'
            """;
    private final JdbcTemplate jdbc;

    @Override public String moduleKey() { return "earthmoving"; }
    @Override public String moduleName() { return "Earthmoving"; }
    @Override public String assetType() { return "EQUIPMENT"; }

    private final RowMapper<Asset> mapper = (rs, i) -> {
        String reg = rs.getString("registration"), serial = rs.getString("serial_number");
        String ref = reg != null && !reg.isBlank() ? reg : serial;
        return new Asset("earthmoving", rs.getObject("id", UUID.class), rs.getString("name"), ref, "EQUIPMENT", rs.getObject("purchase_date", LocalDate.class));
    };

    @Override
    public List<Asset> assets(TenantId tenantId) {
        return jdbc.query(SELECT + " ORDER BY name", mapper, tenantId.getValue());
    }

    @Override
    public Optional<Asset> find(TenantId tenantId, UUID assetId) {
        return jdbc.query(SELECT + " AND id = ?", mapper, tenantId.getValue(), assetId).stream().findFirst();
    }
}
