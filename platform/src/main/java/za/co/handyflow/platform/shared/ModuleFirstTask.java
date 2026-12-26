package za.co.handyflow.platform.shared;

import java.util.UUID;

/**
 * The first useful thing to do in one module, shown on the setup checklist of a company that takes the module. Every module that can be added supplies
 * its own as a Spring bean, because only the module knows what comes first and whether it was done.
 */
public interface ModuleFirstTask {

    /**
     * @param title      an instruction, as in "Create your first invoice"
     * @param path       where it is done in the web app
     * @param permission who may do it
     */
    record Task(String title, String path, String permission) {
        public Task {
            if (title.isBlank() || !path.startsWith("/") || permission.isBlank()) throw new IllegalArgumentException("Not a task: " + title);
        }
    }

    /** The key in module_catalogue. */
    String moduleKey();

    Task firstTask();

    /** Whether the company has done it, or anything else in the module. */
    boolean started(UUID tenantId);
}
