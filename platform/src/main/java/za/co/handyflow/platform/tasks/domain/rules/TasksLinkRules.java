package za.co.handyflow.platform.tasks.domain.rules;

import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Which tables a task's "linked record" can point at, so the server can check the record exists in the caller's company.
 * The table names are fixed here, never taken from a request. Every table listed has an id, a tenant_id and a deleted_at column.
 * A type with two tables (EMPLOYEE) accepts a record found in either.
 */
public final class TasksLinkRules {

    private static final Map<String, List<String>> TABLES = Map.of(
            "QUOTE", List.of("quotes"),
            "INVOICE", List.of("invoices"),
            "CUSTOMER", List.of("customers"),
            "LEASE", List.of("leases"),
            "EMPLOYEE", List.of("hr_employees", "pay_employees"),
            "CREATIVE_JOB", List.of("cre_jobs"),
            "AP_BILL", List.of("ap_bills"),
            "PROPERTY", List.of("properties"),
            "TICKET", List.of("desk_tickets"));

    private TasksLinkRules() {}

    public static Set<String> types() { return TABLES.keySet(); }

    public static List<String> tablesFor(String type) { return TABLES.getOrDefault(type, List.of()); }

    /** One SQL statement taking (id, tenant_id) once per table; true when the record exists and is not deleted. */
    public static String existsSql(String type) {
        List<String> tables = tablesFor(type);
        if (tables.isEmpty()) throw new IllegalArgumentException("Unsupported link type: " + type);
        StringBuilder sb = new StringBuilder("SELECT ");
        for (int i = 0; i < tables.size(); i++) {
            if (i > 0) sb.append(" OR ");
            sb.append("EXISTS (SELECT 1 FROM ").append(tables.get(i))
              .append(" WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL)");
        }
        return sb.toString();
    }
}
