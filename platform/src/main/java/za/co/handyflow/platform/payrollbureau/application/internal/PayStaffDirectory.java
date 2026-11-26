package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.dto.PayOperationsDtos.Staff;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * The bureau's own staff (active users of the tenant), read straight from the users table so the bureau
 * does not depend on the identity module. Own read-only transaction: a failure here cannot poison the caller's.
 */
@Component
@RequiredArgsConstructor
public class PayStaffDirectory {

    private final JdbcTemplate jdbc;

    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public List<Staff> activeStaff(UUID tenantId) {
        return jdbc.query("""
                SELECT u.id, u.first_name, u.last_name, u.email
                FROM users u
                WHERE u.tenant_id = ? AND u.status = 'ACTIVE'
                ORDER BY u.last_name, u.first_name
                """,
                (rs, i) -> new Staff(UUID.fromString(rs.getString("id")),
                        ((rs.getString("first_name") == null ? "" : rs.getString("first_name")) + " "
                                + (rs.getString("last_name") == null ? "" : rs.getString("last_name"))).trim(),
                        rs.getString("email")),
                tenantId);
    }

    public Optional<Staff> find(UUID tenantId, UUID userId) {
        return activeStaff(tenantId).stream().filter(s -> s.userId().equals(userId)).findFirst();
    }
}
