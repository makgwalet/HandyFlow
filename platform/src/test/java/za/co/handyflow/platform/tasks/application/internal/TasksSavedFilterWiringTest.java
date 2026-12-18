package za.co.handyflow.platform.tasks.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Saved filters are private to the person who saved them, need a board they can open, and are limited in number. */
class TasksSavedFilterWiringTest {

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }
    private static String service() throws IOException { return read("src/main/java/za/co/handyflow/platform/tasks/application/internal/TasksService.java"); }
    private static String method(String s, String sig) {
        int a = s.indexOf(sig);
        assertTrue(a > 0, sig);
        return s.substring(a, s.indexOf("\n    }\n", a));
    }

    @Test void everyCallChecksTheBoardIsOneThePersonCanOpenFirst() throws IOException {
        String s = service();
        for (String sig : new String[]{"public List<SavedFilterResponse> getSavedFilters", "public SavedFilterResponse saveFilter", "public void deleteSavedFilter"}) {
            String m = method(s, sig);
            assertTrue(m.indexOf("findBoard(tenantId, boardId)") > 0 && m.indexOf("findBoard(tenantId, boardId)") < m.indexOf("jdbc."), sig);
        }
    }

    @Test void onlyTheOwnersRowsAreReadOrDeleted() throws IOException {
        String s = service();
        assertTrue(method(s, "public List<SavedFilterResponse> getSavedFilters").contains("AND user_id = ?"));
        assertTrue(method(s, "public void deleteSavedFilter").contains("AND user_id = ?"));
        assertTrue(method(s, "public void deleteSavedFilter").contains("tenant_id = ?"));
    }

    @Test void theSameNameReplacesAndTheCountIsLimited() throws IOException {
        String m = method(service(), "public SavedFilterResponse saveFilter");
        assertTrue(m.contains("ON CONFLICT (board_id, user_id, (lower(name))) DO UPDATE"));
        assertTrue(m.contains("TasksSavedFilterRules.MAX_PER_BOARD") && m.contains("TOO_MANY_FILTERS"));
        assertTrue(m.contains("INVALID_FILTER"));
    }

    @Test void theMigrationKeepsNamesUniquePerPersonAndBoard() throws IOException {
        String m = read("src/main/resources/db/migration/V1370__task_saved_filters.sql");
        assertTrue(m.contains("CREATE TABLE IF NOT EXISTS task_saved_filters"));
        assertTrue(m.contains("UNIQUE INDEX IF NOT EXISTS uq_task_saved_filters_name ON task_saved_filters (board_id, user_id, lower(name))"));
        assertTrue(m.contains("ON DELETE CASCADE"));
    }
}
