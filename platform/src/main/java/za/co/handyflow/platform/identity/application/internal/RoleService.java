package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.identity.domain.model.Permission;
import za.co.handyflow.platform.identity.domain.model.Role;
import za.co.handyflow.platform.identity.domain.repository.PermissionRepository;
import za.co.handyflow.platform.identity.domain.repository.RoleRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class RoleService {
    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final JdbcTemplate jdbc;

    public Role createDefaultAdminRole(TenantId tenantId) {
        Role admin = Role.create(
                tenantId,
                "ADMIN",
                "Full system administrator"
        );
        // WHY assign ALL permissions to ADMIN?
        // The first user of a tenant is the owner — they need full access.
        // They can create restricted roles for their employees later.
        List<Permission> allPermissions = permissionRepository.findAll();
        allPermissions.forEach(admin::addPermission);

        return roleRepository.save(admin);
    }

    private record Template(String key, String roleName, String description) {}

    /**
     * Gives a company the starting roles it has not been offered yet, as ordinary roles of its own (see V1042). Each template is applied at
     * most once per company: a role the company later renames or deletes is not put back, and a role of the same name that the company
     * already has is left exactly as it is. No user is given any of these roles. Returns the roles created.
     */
    public List<Role> seedStartingRoles(TenantId tenantId) {
        List<Template> templates = jdbc.query("SELECT template_key, role_name, description FROM role_templates ORDER BY sort_order",
                (rs, i) -> new Template(rs.getString(1), rs.getString(2), rs.getString(3)));
        List<Role> created = new ArrayList<>();
        for (Template t : templates) {
            boolean seeded = Boolean.TRUE.equals(jdbc.queryForObject(
                    "SELECT EXISTS (SELECT 1 FROM tenant_role_template_seeds WHERE tenant_id = ? AND template_key = ?)", Boolean.class, tenantId.getValue(), t.key()));
            boolean taken = roleRepository.existsByNameAndTenantId(t.roleName(), tenantId);
            switch (RoleTemplateRules.decide(seeded, taken)) {
                case ALREADY_SEEDED -> { /* offered before: leave it alone, whatever the company did with it */ }
                case NAME_TAKEN -> record(tenantId, t.key(), null, "NAME_TAKEN");
                case CREATE -> {
                    Role role = Role.create(tenantId, t.roleName(), t.description());
                    Set<String> names = jdbc.queryForList("SELECT permission_name FROM role_template_permissions WHERE template_key = ?", String.class, t.key())
                            .stream().collect(Collectors.toSet());
                    permissionRepository.findByNameIn(names).forEach(role::addPermission);
                    roleRepository.save(role);
                    record(tenantId, t.key(), role, "CREATED");
                    created.add(role);
                }
            }
        }
        if (!created.isEmpty()) log.info("Created {} starting roles for tenant={}", created.size(), tenantId);
        return created;
    }

    private void record(TenantId tenantId, String key, Role role, String outcome) {
        jdbc.update("INSERT INTO tenant_role_template_seeds (tenant_id, template_key, role_id, outcome) VALUES (?, ?, ?, ?) ON CONFLICT DO NOTHING",
                tenantId.getValue(), key, role == null ? null : role.getId(), outcome);
    }
}
