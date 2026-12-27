package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.LookupProvider;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Set;
import java.util.UUID;

/** Employees to choose from. Whoever sees only a team, by right or because people report to them, finds only that team, as in the list of employees. */
@Component
@RequiredArgsConstructor
class EmployeeLookup implements LookupProvider {

    private final EmployeeViewService employees;

    @Override public String kind() { return "employees"; }

    @Override public boolean mayRead(TenantId tenant, Set<String> held, UUID user) {
        return HrAccess.seesAll(held) || HrAccess.teamOnly(held) || employees.isLineManager(tenant, user);
    }

    @Override public Lookup lookup(TenantId tenant, Set<String> held, UUID user) {
        Set<UUID> team = HrAccess.seesAll(held) ? null : employees.teamOf(tenant, user);
        return new Lookup(ListQuery.of("hr_employees", tenant).and("r.deleted_at IS NULL").in("r.id", team).search("r.first_name || ' ' || r.last_name", "r.employee_number")
                        .by("name", ListQuery.Key.text("r.last_name"), ListQuery.Key.text("r.first_name")),
                "r.first_name || ' ' || r.last_name", "concat_ws(' · ', r.employee_number, r.job_title)", "r.status", "r.status <> 'TERMINATED'");
    }
}
