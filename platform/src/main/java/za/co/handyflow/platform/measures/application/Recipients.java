package za.co.handyflow.platform.measures.application;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** The people of a company as they are now, for work without a request: what they may do is read again each time, never remembered from when they asked. */
@Component
@RequiredArgsConstructor
class Recipients {

    /** @param active may sign in now */
    record Someone(UUID id, String name, String email, boolean active, Set<String> held) {
        Viewer at(TenantId tenant) { return new Viewer(tenant, id, held); }
    }

    private final JdbcTemplate jdbc;

    /** Empty when nobody of this company has that ID. */
    Optional<Someone> one(TenantId tenant, UUID person) {
        return jdbc.query("""
                SELECT u.id, COALESCE(NULLIF(TRIM(concat_ws(' ', u.first_name, u.last_name)), ''), u.email), u.email, (u.status = 'ACTIVE' AND (u.ends_at IS NULL OR u.ends_at > now())),
                       ARRAY(SELECT DISTINCT p.name::text FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE ur.user_id = u.id)
                  FROM users u WHERE u.tenant_id = ? AND u.id = ?""",
                (rs, i) -> new Someone(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4), Set.copyOf(Arrays.asList((String[]) rs.getArray(5).getArray()))), tenant.getValue(), person).stream().findFirst();
    }

    /** Who can be chosen for a schedule: active people who hold one of each group of rights. */
    List<Someone> who(TenantId tenant, List<Set<String>> rights) {
        return jdbc.queryForList("SELECT id FROM users WHERE tenant_id = ? AND status = 'ACTIVE' ORDER BY first_name, last_name, email LIMIT 500", UUID.class, tenant.getValue()).stream()
                .map(id -> one(tenant, id)).flatMap(Optional::stream).filter(p -> p.active() && rights.stream().allMatch(any -> any.stream().anyMatch(p.held()::contains))).toList();
    }
}
