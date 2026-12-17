package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class TasksLinkRulesTest {

    @Test void everyDocumentedTypeHasATable() {
        assertEquals(Set.of("QUOTE", "INVOICE", "CUSTOMER", "LEASE", "EMPLOYEE", "CREATIVE_JOB", "AP_BILL", "PROPERTY", "TICKET"), TasksLinkRules.types());
        for (String t : TasksLinkRules.types()) assertFalse(TasksLinkRules.tablesFor(t).isEmpty(), t);
    }

    @Test void tableNamesAreFixedPlainIdentifiers() {
        for (String t : TasksLinkRules.types())
            for (String table : TasksLinkRules.tablesFor(t)) assertTrue(table.matches("[a-z_]+"), table);
    }

    @Test void theCheckIsScopedToTheCompanyAndIgnoresDeletedRecords() {
        String sql = TasksLinkRules.existsSql("QUOTE");
        assertEquals("SELECT EXISTS (SELECT 1 FROM quotes WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL)", sql);
    }

    @Test void anEmployeeMayBeInEitherEmployeeTable() {
        String sql = TasksLinkRules.existsSql("EMPLOYEE");
        assertTrue(sql.contains("FROM hr_employees") && sql.contains("FROM pay_employees") && sql.contains(" OR "));
        assertEquals(4, sql.chars().filter(c -> c == '?').count(), "an id and a company per table");
    }

    @Test void anUnknownTypeHasNoTablesAndNoSql() {
        assertEquals(List.of(), TasksLinkRules.tablesFor("NOPE"));
        assertThrows(IllegalArgumentException.class, () -> TasksLinkRules.existsSql("NOPE"));
    }
}
