package za.co.handyflow.platform.workers.application;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.BusinessTime;

import java.time.Instant;
import java.util.UUID;

/**
 * One line for each person, app and day, in South African days, which are the days of the invoices. Signing in with the PIN counts, and so does work captured on that day,
 * whenever it arrives. Renewing a session in the background does not: somebody who is only signed in is not working.
 */
@Component
@RequiredArgsConstructor
public class ActivityDays {

    private final JdbcTemplate jdbc;

    public void count(UUID tenant, UUID member, String app, Instant at) {
        jdbc.update("INSERT INTO worker_activity_days (tenant_id, membership_id, app, day) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING", tenant, member, app, java.sql.Date.valueOf(BusinessTime.businessDateOf(BusinessTime.DEFAULT_ZONE, at)));
    }
}
