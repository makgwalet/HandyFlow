package za.co.handyflow.platform.usage;

import za.co.handyflow.platform.shared.TenantId;

import java.util.List;

/**
 * Desk's use of the shared usage structure: what a company has used against its tier, and the caps and tier features
 * Desk asks about. Whether a cap is enforced is a setting (off until the limits are finally approved), so callers always ask here.
 * Caps only ever stop NEW work (a new ticket, a new file); reading, replying, updating and closing existing tickets is never refused.
 */
public interface DeskUsageFacade {

    String FEATURE_MAJOR_INCIDENT = "DESK_MAJOR_INCIDENT";
    String FEATURE_ADVANCED_AUTOMATION = "DESK_ADVANCED_AUTOMATION";
    String FEATURE_CHANGE_MANAGEMENT = "DESK_CHANGE_MANAGEMENT";
    String FEATURE_ENTERPRISE_REPORTING = "DESK_ENTERPRISE_REPORTING";

    /** metered is false for a meter that is defined but not counted yet (automation runs, API calls). */
    record Meter(String key, String label, String unit, long used, Integer limit, Integer percent, String level, boolean metered) {}

    record Feature(String key, String label, boolean enabled) {}

    /** tier is null when none has been assigned: then there are no limits and every feature is available. */
    record Snapshot(String period, String tier, boolean limitsProvisional, boolean enforced,
                    List<Meter> meters, List<Feature> features) {}

    Snapshot snapshot(TenantId tenantId);

    /** Refuses with 409 DESK_TICKET_CAP_REACHED when the monthly ticket cap is switched on and used up. */
    void requireTicketCapacity(TenantId tenantId);

    /** Refuses with 409 DESK_STORAGE_CAP_REACHED when adding this many bytes would pass the storage cap. */
    void requireStorageCapacity(TenantId tenantId, long addBytes);

    /** Refuses with 403 DESK_FEATURE_NOT_IN_TIER when the company's tier does not include the feature. */
    void requireFeature(TenantId tenantId, String featureKey);
}
