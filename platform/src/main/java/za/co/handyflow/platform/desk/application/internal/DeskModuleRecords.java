package za.co.handyflow.platform.desk.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class DeskModuleRecords extends SqlModuleRecords {

    DeskModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "desk",
                records("tickets", "desk_tickets"), records("help articles", "desk_kb_articles"), files("ticket attachments", "desk_attachments"));
    }
}
