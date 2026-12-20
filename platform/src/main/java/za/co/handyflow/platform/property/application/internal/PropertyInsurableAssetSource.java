package za.co.handyflow.platform.property.application.internal;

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

/**
 * Property's buildings, for Insurance's cover views. Buildings managed for an owner who insures them themselves can be marked
 * "not needed" in the cover-gap report, so they do not show as gaps.
 */
@Component("propertyInsurableAssetSource")
@RequiredArgsConstructor
class PropertyInsurableAssetSource implements InsurableAssetSource {

    private static final String SELECT = """
            SELECT id, name, NULLIF(concat_ws(', ', NULLIF(address->>'street', ''), NULLIF(address->>'suburb', '')), '') AS reference, purchase_date
            FROM properties WHERE tenant_id = ? AND active = true AND deleted_at IS NULL
            """;
    private final JdbcTemplate jdbc;

    @Override public String moduleKey() { return "property"; }
    @Override public String moduleName() { return "Property"; }
    @Override public String assetType() { return "PROPERTY"; }

    private final RowMapper<Asset> mapper = (rs, i) ->
            new Asset("property", rs.getObject("id", UUID.class), rs.getString("name"), rs.getString("reference"), "PROPERTY", rs.getObject("purchase_date", LocalDate.class));

    @Override
    public List<Asset> assets(TenantId tenantId) {
        return jdbc.query(SELECT + " ORDER BY name", mapper, tenantId.getValue());
    }

    @Override
    public Optional<Asset> find(TenantId tenantId, UUID assetId) {
        return jdbc.query(SELECT + " AND id = ?", mapper, tenantId.getValue(), assetId).stream().findFirst();
    }
}
