package za.co.handyflow.platform.bookings.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class BookingsModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    BookingsModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "bookings",
                records("bookings", "bookings"), records("services", "booking_services"), records("staff members", "booking_staff"));
    }

    @Override
    public Task firstTask() { return new Task("Add a service that people can book", "/bookings", "BOOKINGS_SETUP"); }
}
