package za.co.handyflow.platform.fuel;

import za.co.handyflow.platform.shared.DomainEvent;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/**
 * Published when a dispatch that went to a vehicle is reversed (audit E5). Fleet removes the fill-up it created from that dispatch, so the
 * vehicle's fuel cost and cost per km are not counted twice or for fuel that never left the tank.
 */
public record FuelDispatchReversedEvent(TenantId tenantId, UUID dispatchId, UUID vehicleId, Instant occurredOn) implements DomainEvent {

    public static FuelDispatchReversedEvent of(TenantId tenantId, UUID dispatchId, UUID vehicleId) {
        return new FuelDispatchReversedEvent(tenantId, dispatchId, vehicleId, Instant.now());
    }
}
