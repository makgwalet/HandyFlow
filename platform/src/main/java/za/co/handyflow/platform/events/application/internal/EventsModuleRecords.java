package za.co.handyflow.platform.events.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class EventsModuleRecords extends SqlModuleRecords {

    EventsModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "events",
                records("events", "events"), records("guests", "event_guests"));
    }
}
