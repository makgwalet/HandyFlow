package za.co.handyflow.platform.fleet.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.fleet.domain.model.TelematicsSettings;
import za.co.handyflow.platform.fleet.domain.repository.TelematicsSettingsRepository;

import java.time.LocalDate;
import java.time.ZoneId;

/** Daily at 03:30 SAST: for companies that switched it on, works out yesterday's trips from tracker data and offers them for confirmation. */
@Slf4j
@Component
@RequiredArgsConstructor
public class FleetTripSuggestionScheduler {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.SchedulerLease lease;

    private final TelematicsSettingsRepository settingsRepository;
    private final TripSuggestionService service;

    @Scheduled(cron = "0 30 3 * * *", zone = "Africa/Johannesburg")
    public void suggestTrips() {
        if (lease == null) run(); else lease.runExclusively("fleet-trip-suggestions", java.time.Duration.ofMinutes(30), this::run);
    }

    void run() {
        LocalDate yesterday = LocalDate.now(SAST).minusDays(1);
        int total = 0, failed = 0;
        for (TelematicsSettings s : settingsRepository.findAllBySuggestTripsTrue()) {
            try {
                total += service.deriveForDay(s.getTenantId(), yesterday);
            } catch (RuntimeException e) {
                failed++;
                log.warn("Trip suggestions failed for tenant={}: {}", s.getTenantId(), e.getMessage());
            }
        }
        log.info("Trip suggestion sweep complete — day={} new suggestions={} companies failed={}", yesterday, total, failed);
    }
}
