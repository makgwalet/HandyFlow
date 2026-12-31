package za.co.handyflow.platform.bookingagency.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlUsageMeter;

/** A client business that is active. The people who book with it do not count. */
@Component
class BookingAgencyUsageMeter extends SqlUsageMeter {

    BookingAgencyUsageMeter(JdbcTemplate jdbc) {
        super(jdbc, "bookingagency", "active client", "active clients", false, """
                SELECT id FROM booka_agency_clients WHERE tenant_id = :tenant AND status = 'ACTIVE' AND deleted_at IS NULL AND created_at < :to
                """);
    }
}
