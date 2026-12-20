package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;

/**
 * Who holds permissions that should not sit with one person (PR-26). It only reports: nobody is blocked, and a one-person business will always show up.
 * The pairs are the ones this module can act on today.
 */
@Service
@RequiredArgsConstructor
public class PropertyAccessCheckService {

    public record Pair(String key, String permissionA, String permissionB, String why) {}
    public record Finding(UUID userId, String user, String pair, String why) {}

    public static final List<Pair> PAIRS = List.of(
            new Pair("MONEY_AND_APPROVE", "PROPERTY_FINANCE", "PROPERTY_APPROVE", "Can record money and also approve the changes, waivers and refunds that others raise."),
            new Pair("LEASE_AND_APPROVE", "PROPERTY_LEASE", "PROPERTY_APPROVE", "Can change leases and approve rent changes."),
            new Pair("MANAGE_AND_APPROVE", "PROPERTY_MANAGE", "PROPERTY_APPROVE", "Can appoint a contractor and approve quotes above the owner's limit."),
            new Pair("SETUP_AND_FINANCE", "PROPERTY_SETUP", "PROPERTY_FINANCE", "Can change the accounts and settings and also post money."));

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public List<Finding> findings(TenantId t) {
        Map<UUID, Set<String>> perms = new TreeMap<>();
        Map<UUID, String> names = new TreeMap<>();
        jdbc.query("""
                SELECT DISTINCT u.id, COALESCE(NULLIF(trim(concat(u.first_name, ' ', u.last_name)), ''), u.email), p.name
                  FROM users u JOIN user_roles ur ON ur.user_id = u.id JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id
                 WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND p.name LIKE 'PROPERTY\\_%'""", rs -> {
            UUID id = rs.getObject(1, UUID.class);
            names.put(id, rs.getString(2));
            perms.computeIfAbsent(id, k -> new TreeSet<>()).add(rs.getString(3));
        }, t.getValue());
        List<Finding> out = new ArrayList<>();
        perms.forEach((id, set) -> {
            for (Pair p : PAIRS) if (set.contains(p.permissionA()) && set.contains(p.permissionB())) out.add(new Finding(id, names.get(id), p.key(), p.why()));
        });
        return out;
    }
}
