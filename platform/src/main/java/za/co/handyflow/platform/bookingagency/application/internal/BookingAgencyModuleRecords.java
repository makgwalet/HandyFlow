package za.co.handyflow.platform.bookingagency.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class BookingAgencyModuleRecords extends SqlModuleRecords {

    BookingAgencyModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "bookingagency",
                records("clients", "booka_agency_clients"), records("bookings", "booka_bookings"), records("invoices", "booka_invoices"));
    }
}
