package za.co.handyflow.platform.shared;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * How a module tells Insurance which things the business owns and could insure, without either module depending on the other.
 * <p>
 * A module implements this as a Spring bean in its own package; Insurance collects every implementation. Rules for implementers:
 * read-only and tenant-scoped; return only things still in use (not sold, retired or deleted); keep the name and reference short
 * and human (a registration number, a serial number, a building name); never include personal information.
 */
public interface InsurableAssetSource {

    /** The module's billing key, for example "fleet". Insurance only asks a tenant's modules it actually has. */
    String moduleKey();

    /** The module's name as shown to people, for example "Fleet". */
    String moduleName();

    /** VEHICLE, EQUIPMENT or PROPERTY (matches the asset types an insurance policy item can have). */
    String assetType();

    List<Asset> assets(TenantId tenantId);

    Optional<Asset> find(TenantId tenantId, UUID assetId);

    /** One insurable thing. {@code acquiredOn} may be null when the module does not know. */
    record Asset(String moduleKey, UUID id, String name, String reference, String assetType, LocalDate acquiredOn) {}
}
