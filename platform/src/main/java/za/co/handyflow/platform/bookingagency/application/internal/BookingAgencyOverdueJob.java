package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Every night, invoices that have gone past their due date with money still owed become OVERDUE. One statement for all
 * tenants, so it needs no tenant context. Running it twice does no harm.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BookingAgencyOverdueJob {

    private final JdbcTemplate jdbc;

    @Scheduled(cron = "0 15 1 * * *", zone = "Africa/Johannesburg")
    public void markOverdue() {
        int n = markOverdue(LocalDate.now(ZoneId.of("Africa/Johannesburg")));
        if (n > 0) log.info("Booking agency: {} invoice(s) marked overdue", n);
    }

    /** Public so a test or an admin tool can run it for a chosen day. Returns how many invoices changed. */
    public int markOverdue(LocalDate today) {
        return jdbc.update("UPDATE booka_invoices SET status = 'OVERDUE' WHERE status IN ('SENT','PARTIAL') AND due_date < ? AND total > amount_paid + credited_amount + credit_moved", today);
    }
}
