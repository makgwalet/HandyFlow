package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fleet.domain.model.FuelFillup;
import za.co.handyflow.platform.fleet.domain.model.Vehicle;
import za.co.handyflow.platform.fleet.domain.repository.FuelFillupRepository;
import za.co.handyflow.platform.fleet.domain.repository.VehicleRepository;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * <p>
 * Daily 07:00 SAST: looks at the fill-ups recorded in the last 24 hours and, per vehicle, tells
 * tenant admins about abnormal consumption or theft / data-quality indicators that involve them —
 * one notification per vehicle, at most {@value #MAX_LINES} lines. Same trade-off as the other fleet
 * schedulers: the 24-hour window makes it idempotent without an "already sent" flag, but a day the
 * job doesn't run is a day of alerts missed (the alert feed endpoint still shows everything).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FleetFuelAnomalyScheduler {

    private static final int MAX_LINES = 5;
    private static final int MAX_VEHICLES_SHOWN = 15;

    private final FuelFillupRepository fuelFillupRepository;
    private final VehicleRepository vehicleRepository;
    private final FuelAnalyticsService analyticsService;
    private final NotificationService notificationService;
    private final TenantAdminRecipients tenantAdminRecipients;

    /** Optional, so constructors and tests are unchanged. One node runs the sweep. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.SchedulerLease lease;

    @Scheduled(cron = "0 0 7 * * *", zone = "Africa/Johannesburg")
    public void checkRecentFillups() {
        if (lease == null) runRecentFillups();
        else lease.runExclusively("fleet-fuel-anomalies", java.time.Duration.ofMinutes(30), this::runRecentFillups);
    }

    /** One digest per company, not one message per vehicle: 80 vehicles with anomalies is one notification, not 80. */
    void runRecentFillups() {
        Instant since = Instant.now().minus(24, ChronoUnit.HOURS);
        List<FuelFillup> recent = fuelFillupRepository.findCreatedSince(since);
        if (recent.isEmpty()) return;

        Map<UUID, Set<UUID>> newByVehicle = new HashMap<>();
        for (FuelFillup f : recent) {
            newByVehicle.computeIfAbsent(f.getVehicleId(), k -> new HashSet<>()).add(f.getId());
        }

        Map<TenantId, List<String>> sectionsByTenant = new java.util.LinkedHashMap<>();
        Map<TenantId, UUID> firstVehicle = new HashMap<>();
        for (Map.Entry<UUID, Set<UUID>> e : newByVehicle.entrySet()) {
            Vehicle vehicle = vehicleRepository.findById(e.getKey()).filter(v -> !v.isDeleted()).orElse(null);
            if (vehicle == null) continue;

            TenantId tenantId = vehicle.getTenantId();
            List<String> lines = analyticsService.detectAnomalies(tenantId, vehicle, e.getValue());
            if (lines.isEmpty()) continue;

            String body = vehicle.getRegistration() + ":\n• " + String.join("\n• ", lines.subList(0, Math.min(MAX_LINES, lines.size())));
            if (lines.size() > MAX_LINES) body += "\n…and " + (lines.size() - MAX_LINES) + " more";
            sectionsByTenant.computeIfAbsent(tenantId, k -> new ArrayList<>()).add(body);
            firstVehicle.putIfAbsent(tenantId, vehicle.getId());
        }

        int sent = 0;
        for (Map.Entry<TenantId, List<String>> t : sectionsByTenant.entrySet()) {
            List<Recipient> recipients = tenantAdminRecipients.resolveTenantAdmins(t.getKey());
            if (recipients.isEmpty()) continue;
            List<String> sections = t.getValue();
            String shown = String.join("\n\n", sections.subList(0, Math.min(MAX_VEHICLES_SHOWN, sections.size())));
            if (sections.size() > MAX_VEHICLES_SHOWN) shown += "\n\n…and " + (sections.size() - MAX_VEHICLES_SHOWN) + " more vehicles";
            boolean one = sections.size() == 1;
            notificationService.send(NotificationRequest.builder()
                    .tenantId(t.getKey())
                    .type(NotificationType.FUEL_ANOMALY_DETECTED)
                    .title(one ? "Fuel anomaly: " + sections.get(0).substring(0, sections.get(0).indexOf(':')) : "Fuel anomalies on " + sections.size() + " vehicles")
                    .message("Recent fuel records need a look:\n\n" + shown
                            + "\n\nThese are indicators, not proof — check the receipts and odometer readings.")
                    .actionUrl(one ? FleetLinks.vehicle(firstVehicle.get(t.getKey())) : "/fleet/fuel-analytics")
                    .sourceModule("fleet")
                    .sourceEntityId(firstVehicle.get(t.getKey()).toString())
                    .recipients(recipients)
                    .build());
            sent++;
        }
        log.info("Fuel anomaly sweep complete — vehicles with new fill-ups={} digests sent={}", newByVehicle.size(), sent);
    }
}
