package za.co.handyflow.platform.bookings.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class BookingsModuleRecords extends SqlModuleRecords {

    BookingsModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "bookings",
                records("bookings", "bookings"), records("services", "booking_services"), records("staff members", "booking_staff"));
    }
}
