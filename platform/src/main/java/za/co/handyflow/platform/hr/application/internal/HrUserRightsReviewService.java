package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.dto.HrUserRightsReviewResponse;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Which roles used to reach HR through USER_READ or USER_UPDATE and no longer do. Worked out from the roles as they are now, so it
 * empties as the company gives those roles the HR rights they need. Nothing is granted automatically.
 */
@Service
@RequiredArgsConstructor
public class HrUserRightsReviewService {

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public HrUserRightsReviewResponse review(TenantId tenantId) {
        Map<UUID, String> names = new LinkedHashMap<>();
        Map<UUID, Integer> users = new HashMap<>();
        Map<UUID, Set<String>> held = new HashMap<>();
        jdbc.query("""
                SELECT r.id AS role_id, r.name AS role_name, p.name AS perm,
                       (SELECT COUNT(*) FROM user_roles ur WHERE ur.role_id = r.id)::int AS users_in_role
                FROM roles r JOIN role_permissions rp ON rp.role_id = r.id JOIN permissions p ON p.id = rp.permission_id
                WHERE r.tenant_id = ? AND r.id IN (
                    SELECT rp2.role_id FROM role_permissions rp2 JOIN permissions p2 ON p2.id = rp2.permission_id
                    WHERE p2.name IN ('USER_READ', 'USER_UPDATE'))
                ORDER BY r.name""", rs -> {
            UUID id = (UUID) rs.getObject("role_id");
            names.putIfAbsent(id, rs.getString("role_name"));
            users.put(id, rs.getInt("users_in_role"));
            held.computeIfAbsent(id, k -> new HashSet<>()).add(rs.getString("perm"));
        }, tenantId.getValue());
        List<HrUserRightsReviewResponse.Role> roles = new ArrayList<>();
        int people = 0;
        for (UUID id : names.keySet()) {
            List<String> loses = HrAccess.lostFromUserRights(held.get(id));
            if (loses.isEmpty()) continue;
            roles.add(new HrUserRightsReviewResponse.Role(id, names.get(id), users.get(id), loses));
            people += users.get(id);
        }
        roles.sort(Comparator.comparingInt(HrUserRightsReviewResponse.Role::usersInRole).reversed().thenComparing(HrUserRightsReviewResponse.Role::roleName));
        return new HrUserRightsReviewResponse(people, roles);
    }
}
