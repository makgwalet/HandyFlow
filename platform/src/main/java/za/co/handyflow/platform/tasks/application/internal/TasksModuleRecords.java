package za.co.handyflow.platform.tasks.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ModuleFirstTask;
import za.co.handyflow.platform.shared.SqlModuleRecords;

@Component
class TasksModuleRecords extends SqlModuleRecords implements ModuleFirstTask {

    TasksModuleRecords(JdbcTemplate jdbc) {
        super(jdbc, "tasks",
                records("boards", "task_boards"), records("tasks", "tasks"), files("attachments", "task_attachments"));
    }

    @Override
    public Task firstTask() { return new Task("Create your first board", "/tasks", "TASKS_MANAGE"); }
}
