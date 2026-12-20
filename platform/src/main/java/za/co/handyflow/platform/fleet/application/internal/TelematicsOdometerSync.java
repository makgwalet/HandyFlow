package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fleet.domain.model.TelematicsOdometerRules;
import za.co.handyflow.platform.fleet.domain.model.TelematicsOdometerRules.Decision;
import za.co.handyflow.platform.fleet.domain.model.TelematicsSettings;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Collection;
import java.util.List;

/**
 * Moves a vehicle's odometer up to what its tracker reports, when the tenant has switched that on and the reading passes
 * {@link TelematicsOdometerRules}. Runs inside the ingest transaction; the vehicle is saved with it. When the new reading makes the
 * vehicle due for service, the administrators are told once, exactly as when a fuel fill-up does the same.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TelematicsOdometerSync {

    private final NotificationService notificationService;
    private final TenantAdminRecipients tenantAdminRecipients;

    /** @return true when the vehicle's odometer was changed */
    public boolean apply(TenantId tenantId, Vehicle vehicle, TelematicsSettings settings, Collection<Double> readings) {
        if (settings == null || !settings.isSyncOdometer() || vehicle == null) return false;
        Double best = TelematicsOdometerRules.best(readings);
        int current = vehicle.getCurrentOdometer() == null ? 0 : vehicle.getCurrentOdometer();
        Decision d = TelematicsOdometerRules.decide(current, best, settings.getOdometerMaxJumpKm());
        if (!d.accepted()) {
            if (d.outcome() == TelematicsOdometerRules.Outcome.TOO_FAR || d.outcome() == TelematicsOdometerRules.Outcome.BEHIND)
                log.debug("Tracker odometer not used vehicle={} outcome={} tracker={} vehicle={}", vehicle.getId(), d.outcome(), best, current);
            return false;
        }
        boolean wasDue = vehicle.isDueForService();
        vehicle.updateOdometer(d.odometer());
        if (!wasDue && vehicle.isDueForService()) notifyServiceDue(tenantId, vehicle);
        return true;
    }

    private void notifyServiceDue(TenantId tenantId, Vehicle vehicle) {
        List<Recipient> recipients = tenantAdminRecipients.resolveTenantAdmins(tenantId);
        if (recipients.isEmpty()) return;
        notificationService.send(NotificationRequest.builder()
                .tenantId(tenantId)
                .type(NotificationType.VEHICLE_SERVICE_DUE)
                .title("Service due: " + vehicle.getRegistration())
                .message(vehicle.getRegistration() + " has reached " + vehicle.getCurrentOdometer()
                        + " km on its tracker and is due for service (interval: " + vehicle.getServiceIntervalKm() + " km).")
                .actionUrl(FleetLinks.vehicle(vehicle.getId()))
                .sourceModule("fleet")
                .sourceEntityId(vehicle.getId().toString())
                .recipients(recipients)
                .build());
    }
}
