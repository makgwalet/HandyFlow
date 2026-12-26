package za.co.handyflow.platform.bookingagency.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class BookingAgencyModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    BookingAgencyModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "bookingagency",
                records("clients", "booka_agency_clients"), records("bookings", "booka_bookings"), records("invoices", "booka_invoices"));
    }

    @Override
    public Task firstTask() { return new Task("Add your first client", "/booking-agency", "BOOKINGAGENCY_SETUP"); }
}
