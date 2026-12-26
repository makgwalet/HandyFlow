package za.co.handyflow.platform.identity.access;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * What a person may do now, for a token. Rights, version and time come from one statement, so they belong together: read one after the other, a role that is taken away
 * in between would give a token with the old rights and the new version, which nothing would refuse.
 */
@Component
@RequiredArgsConstructor
public class MembershipRights {

    /** @param readAt microseconds since 1970, by the clock of the database */
    public record Now(Set<String> permissions, int version, long readAt, boolean active) {}

    private final JdbcTemplate jdbc;

    public Now of(UUID membershipId) {
        return jdbc.query("""
                SELECT u.access_version, floor(extract(epoch FROM now()) * 1000000)::bigint, (u.status = 'ACTIVE' AND (u.ends_at IS NULL OR u.ends_at > now())),
                       ARRAY(SELECT DISTINCT p.name::text FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE ur.user_id = u.id)
                  FROM users u WHERE u.id = ?""",
                (rs, i) -> new Now(new TreeSet<>(Arrays.asList((String[]) rs.getArray(4).getArray())), rs.getInt(1), rs.getLong(2), rs.getBoolean(3)), membershipId)
                .stream().findFirst().orElse(new Now(Set.of(), 0, 0, false));
    }
}
