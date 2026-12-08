package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

/** Who in the practice can see every client (ACCOUNTANT_ALL_CLIENTS), and through which role. Read only. */
@Service
@RequiredArgsConstructor
public class AllClientsReportService {

    public record Person(UUID userId, String name, String email, List<String> roles) {}
    public record Report(List<Person> people, long activeStaffWithAccountantAccess, long activeClients) {}

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public Report report(TenantId tenantId) {
        UUID t = tenantId.getValue();
        record Row(UUID id, String name, String email, String role) {}
        List<Row> rows = jdbc.query("""
                SELECT u.id, TRIM(u.first_name || ' ' || u.last_name), u.email, r.name
                  FROM users u
                  JOIN user_roles ur ON ur.user_id = u.id
                  JOIN roles r ON r.id = ur.role_id AND r.tenant_id = u.tenant_id
                  JOIN role_permissions rp ON rp.role_id = r.id
                  JOIN permissions p ON p.id = rp.permission_id AND p.name = 'ACCOUNTANT_ALL_CLIENTS'
                 WHERE u.tenant_id = ? AND u.status = 'ACTIVE'
                 ORDER BY 2, r.name""",
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)), t);
        java.util.Map<UUID, Person> by = new java.util.LinkedHashMap<>();
        for (Row r : rows) {
            Person p = by.computeIfAbsent(r.id(), k -> new Person(r.id(), r.name(), r.email(), new java.util.ArrayList<>()));
            p.roles().add(r.role());
        }
        Long staff = jdbc.queryForObject("""
                SELECT count(DISTINCT u.id) FROM users u
                  JOIN user_roles ur ON ur.user_id = u.id
                  JOIN role_permissions rp ON rp.role_id = ur.role_id
                  JOIN permissions p ON p.id = rp.permission_id AND p.name LIKE 'ACCOUNTANT_%'
                 WHERE u.tenant_id = ? AND u.status = 'ACTIVE'""", Long.class, t);
        Long clients = jdbc.queryForObject("SELECT count(*) FROM acc_clients WHERE tenant_id = ? AND deleted_at IS NULL AND active", Long.class, t);
        return new Report(List.copyOf(by.values()), staff == null ? 0 : staff, clients == null ? 0 : clients);
    }
}
