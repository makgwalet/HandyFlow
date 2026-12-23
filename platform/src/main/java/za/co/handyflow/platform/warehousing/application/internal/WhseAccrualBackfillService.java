package za.co.handyflow.platform.warehousing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Manager-run catch-up of storage accrual for days the nightly job missed (finding W-11). It runs the same
 * {@link WhseStorageAccrualService#accrueForTenant} the nightly job runs, one day at a time, so a day already accrued is left alone and
 * running it twice writes nothing new. It also runs the activity accrual (0951). It never edits or deletes an accrual and never touches an invoice. Days accrued late appear as
 * unbilled storage and go onto the client's next invoice.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WhseAccrualBackfillService {

    private final WhseStorageAccrualService accrualService;
    private final WhseActivityAccrualService activityAccrualService;

    public record DayResult(LocalDate date, int rowsWritten, boolean failed) {}
    public record Result(List<DayResult> days, int totalRowsWritten, int failedDays) {}

    public Result run(UUID tenantId, LocalDate from, LocalDate to) {
        LocalDate yesterday = LocalDate.now(accrualService.zone()).minusDays(1);
        List<LocalDate> days = WhseAccrualBackfillRules.days(from, to, yesterday);
        List<DayResult> results = new ArrayList<>();
        int total = 0, failed = 0;
        for (LocalDate day : days) {
            try {
                int n = accrualService.accrueForTenant(tenantId, day) + activityAccrualService.accrueForTenant(tenantId, day);
                total += n;
                results.add(new DayResult(day, n, false));
            } catch (Exception e) {
                failed++;
                log.error("[Warehousing] Accrual back-fill failed tenant={} date={}: {}", tenantId, day, e.getMessage(), e);
                results.add(new DayResult(day, 0, true));
            }
        }
        log.info("[Warehousing] Accrual back-fill tenant={} from={} to={} written={} failedDays={}", tenantId, from, to, total, failed);
        return new Result(results, total, failed);
    }
}
