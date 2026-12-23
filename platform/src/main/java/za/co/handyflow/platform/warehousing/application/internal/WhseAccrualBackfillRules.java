package za.co.handyflow.platform.warehousing.application.internal;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Which days a manager may ask storage accrual to make up. The nightly job re-checks only the last few nights; this covers a longer
 * outage. Pure rules: only whole days that have finished, oldest first, and a bounded span so one request cannot run for hours.
 */
final class WhseAccrualBackfillRules {

    /** Most days one request may cover. */
    static final int MAX_DAYS = 62;

    private WhseAccrualBackfillRules() {}

    /** @param yesterday the last finished day in the billing zone */
    static List<LocalDate> days(LocalDate from, LocalDate to, LocalDate yesterday) {
        if (from == null || to == null) throw bad("Give both a first and a last day.", "BACKFILL_DATES");
        if (to.isBefore(from)) throw bad("The last day cannot be before the first day.", "BACKFILL_DATES");
        if (to.isAfter(yesterday)) throw bad("Only finished days can be accrued. The last day can be yesterday at the latest.", "BACKFILL_FUTURE");
        long span = java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1;
        if (span > MAX_DAYS) throw bad("Ask for at most " + MAX_DAYS + " days at a time.", "BACKFILL_TOO_LONG");
        List<LocalDate> out = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) out.add(d);
        return out;
    }

    private static HandyFlowException bad(String msg, String code) {
        return new HandyFlowException(msg, HttpStatus.BAD_REQUEST, code);
    }
}
