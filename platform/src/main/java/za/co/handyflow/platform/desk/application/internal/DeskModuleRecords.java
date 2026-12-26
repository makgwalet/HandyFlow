package za.co.handyflow.platform.desk.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class DeskModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    DeskModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "desk",
                records("tickets", "desk_tickets"), records("help articles", "desk_kb_articles"), files("ticket attachments", "desk_attachments"));
    }

    @Override
    public Task firstTask() { return new Task("Log your first ticket", "/desk", "DESK_MANAGE"); }
}
