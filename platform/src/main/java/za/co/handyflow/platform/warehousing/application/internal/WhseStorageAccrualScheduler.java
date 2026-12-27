package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SchedulerLease;
import za.co.handyflow.platform.warehousing.domain.model.WhseProfile;
import za.co.handyflow.platform.warehousing.domain.repository.WhseProfileRepository;

import java.time.Duration;
import java.time.LocalDate;

/** Daily accrual for every warehousing tenant. One tenant failing does not stop the others. */
@Slf4j
@Component
@RequiredArgsConstructor
public class WhseStorageAccrualScheduler {

    /** Optional so a class built by hand in a test still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SchedulerLease lease;

    private final WhseProfileRepository profileRepository;
    private final WhseStorageAccrualService accrualService;
    private final WhseActivityAccrualService activityAccrualService;

    /** Days re-checked on every run, so a night the job missed is made up. Days already accrued are left alone. */
    static final int CATCH_UP_DAYS = 3;

    /** The days a run covers, oldest first: {@link #CATCH_UP_DAYS} days ending on {@code yesterday}. */
    static java.util.List<LocalDate> daysToCheck(LocalDate yesterday) {
        java.util.List<LocalDate> days = new java.util.ArrayList<>();
        for (int back = CATCH_UP_DAYS - 1; back >= 0; back--) days.add(yesterday.minusDays(back));
        return days;
    }

    /** Just after midnight, so the day being accrued is complete and includes late movements. */
    @Scheduled(cron = "0 15 0 * * *", zone = "${handyflow.warehousing.billing-zone:Africa/Johannesburg}")
    public void accrueRecentDays() {
        SchedulerLease.run(lease, "warehousing.WhseStorageAccrualScheduler.accrueRecentDays", Duration.ofMinutes(60), this::accrueRecentDaysNow);
    }

    void accrueRecentDaysNow() {
        LocalDate yesterday = LocalDate.now(accrualService.zone()).minusDays(1);
        for (WhseProfile profile : profileRepository.findAll()) {
            for (LocalDate day : daysToCheck(yesterday)) {
                try {
                    accrualService.accrueForTenant(profile.getTenantId(), day);
                } catch (Exception e) {
                    log.error("[Warehousing] Storage accrual failed tenant={} date={}: {}",
                            profile.getTenantId(), day, e.getMessage(), e);
                }
                try {
                    activityAccrualService.accrueForTenant(profile.getTenantId(), day);
                } catch (Exception e) {
                    log.error("[Warehousing] Activity accrual failed tenant={} date={}: {}",
                            profile.getTenantId(), day, e.getMessage(), e);
                }
            }
        }
    }
}
