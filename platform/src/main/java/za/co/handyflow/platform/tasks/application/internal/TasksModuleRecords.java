package za.co.handyflow.platform.tasks.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class TasksModuleRecords extends SqlModuleRecords {

    TasksModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "tasks",
                records("boards", "task_boards"), records("tasks", "tasks"), files("attachments", "task_attachments"));
    }
}
