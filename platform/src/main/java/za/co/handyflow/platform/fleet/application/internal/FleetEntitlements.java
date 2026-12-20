package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import za.co.handyflow.platform.admin.ModuleTierFacade;
import za.co.handyflow.platform.fleet.domain.model.FleetEntitlementRules;
import za.co.handyflow.platform.fleet.domain.model.FleetEntitlementRules.Feature;
import za.co.handyflow.platform.fleet.domain.model.FleetEntitlementRules.Level;
import za.co.handyflow.platform.fleet.domain.model.FleetEntitlementRules.Mode;
import za.co.handyflow.platform.fleet.domain.model.FleetEntitlementRules.Tier;
import za.co.handyflow.platform.fleet.domain.repository.AssetAttachmentRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Arrays;
import java.util.List;

/**
 * Checks what the tenant's Fleet plan allows and reads the vehicle meter. Controlled by {@code handyflow.fleet.entitlements}:
 * {@code off} (default, nothing is checked), {@code report} (a problem is logged as FLEET-ENTITLEMENT-REPORT, nothing refused) or
 * {@code enforce} (refused with 402). A tenant with no assigned tier is unlimited in every mode. Only adding a vehicle or creating
 * a gated record is ever refused; see {@link FleetEntitlementRules} for what is never refused.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FleetEntitlements {

    private final VehicleRepository vehicleRepository;
    private final AssetAttachmentRepository attachmentRepository;

    @Autowired(required = false)
    private ModuleTierFacade tierFacade;

    @Value("${handyflow.fleet.entitlements:off}")
    private String modeSetting = "off";

    /** What the plan card shows. Caps are null when unlimited. */
    public record Status(String tier, String mode, long poweredVehicles, Integer poweredCap, long trailers, long implementsInService,
                         long nonPoweredAssets, String level, String message, boolean telematicsAddOn, List<String> features) {}

    public Mode mode() { return Mode.of(modeSetting); }

    @Transactional(readOnly = true)
    public Tier tier(TenantId tenantId) {
        if (tierFacade == null) return Tier.UNTIERED;
        return FleetEntitlementRules.tier(tierFacade.currentTier(tenantId.getValue(), FleetEntitlementRules.MODULE_KEY).orElse(null));
    }

    boolean telematicsAddOn(TenantId tenantId) {
        return tierFacade != null && tierFacade.currentTier(tenantId.getValue(), FleetEntitlementRules.TELEMATICS_ADD_ON_KEY).isPresent();
    }

    @Transactional(readOnly = true)
    public Status status(TenantId tenantId) {
        Tier t = tier(tenantId);
        boolean addOn = telematicsAddOn(tenantId);
        long powered = vehicleRepository.countActivePowered(tenantId);
        long trailers = vehicleRepository.countActiveTrailers(tenantId);
        long implementsCount = attachmentRepository.countInService(tenantId);
        Level level = FleetEntitlementRules.level(t, powered);
        return new Status(t == Tier.UNTIERED ? "None" : t.label(), mode().name().toLowerCase(), powered,
                t.unlimited() ? null : t.poweredCap(), trailers, implementsCount, trailers + implementsCount, level.name(),
                FleetEntitlementRules.levelMessage(t, powered), addOn,
                Arrays.stream(Feature.values()).filter(f -> FleetEntitlementRules.allows(t, f, addOn)).map(Feature::label).toList());
    }

    /** Refuses (or reports) when {@code adding} more powered vehicles would pass the plan's cap. */
    @Transactional(readOnly = true)
    public void requireVehicles(TenantId tenantId, long adding) {
        if (mode() == Mode.OFF) return;
        Tier t = tier(tenantId);
        if (t.unlimited()) return;
        outcome(tenantId, FleetEntitlementRules.vehicleProblem(t, vehicleRepository.countActivePowered(tenantId), adding));
    }

    /** How many more powered vehicles fit; Integer.MAX_VALUE when unlimited or not enforcing. Used by the import to stop cleanly. */
    @Transactional(readOnly = true)
    public int vehicleRoom(TenantId tenantId) {
        if (mode() != Mode.ENFORCE) return Integer.MAX_VALUE;
        Tier t = tier(tenantId);
        if (t.unlimited()) return Integer.MAX_VALUE;
        return (int) Math.max(0, t.poweredCap() - vehicleRepository.countActivePowered(tenantId));
    }

    @Transactional(readOnly = true)
    public void requireFeature(TenantId tenantId, Feature feature) {
        if (mode() == Mode.OFF) return;
        outcome(tenantId, FleetEntitlementRules.featureProblem(tier(tenantId), feature, telematicsAddOn(tenantId)));
    }

    private void outcome(TenantId tenantId, String problem) {
        if (problem == null) return;
        if (mode() == Mode.ENFORCE) throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, problem);
        log.warn("FLEET-ENTITLEMENT-REPORT tenant={} {}", tenantId, problem);
    }
}
