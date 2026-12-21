package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.HrRoleTemplates;
import za.co.handyflow.platform.hr.dto.HrRoleTemplateResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Lists the HR and payroll starting roles and adds one to a company when someone there asks for it. Off until chosen: nothing here runs
 * on its own, and no user is given the role that is created.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class HrRoleTemplateService {

    private final JdbcTemplate jdbc;

    @Transactional(readOnly = true)
    public HrRoleTemplateResponse list(TenantId tenantId) {
        Set<String> taken = Set.copyOf(jdbc.queryForList("SELECT name FROM roles WHERE tenant_id = ?", String.class, tenantId.getValue()));
        return new HrRoleTemplateResponse(
                HrRoleTemplates.list().stream().map(t -> new HrRoleTemplateResponse.Template(
                        t.key(), t.name(), t.description(), t.permissions().stream().sorted().toList(), taken.contains(t.name()))).toList(),
                HrRoleTemplates.conflicts().stream().map(c -> new HrRoleTemplateResponse.Conflict(c.a(), c.b(), c.why())).toList());
    }

    @Transactional
    public HrRoleTemplateResponse.Added add(TenantId tenantId, String key) {
        HrRoleTemplates.Template t = HrRoleTemplates.byKey(key).orElseThrow(() -> new ResourceNotFoundException("Role template", String.valueOf(key)));
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM roles WHERE tenant_id = ? AND name = ?", Integer.class, tenantId.getValue(), t.name());
        if (exists != null && exists > 0)
            throw new IllegalStateException("A role called \"" + t.name() + "\" already exists. Edit that one, or rename it before adding this template.");
        UUID roleId = UUID.randomUUID();
        jdbc.update("INSERT INTO roles (id, tenant_id, name, description) VALUES (?, ?, ?, ?)", roleId, tenantId.getValue(), t.name(), shorten(t.description()));
        List<String> given = new ArrayList<>(), missing = new ArrayList<>();
        for (String p : t.permissions().stream().sorted().toList()) {
            int n = jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions WHERE name = ?", roleId, p);
            (n > 0 ? given : missing).add(p);
        }
        log.info("HR role template {} added for tenant={} as role={}", t.key(), tenantId, roleId);
        return new HrRoleTemplateResponse.Added(roleId, t.name(), given, missing);
    }

    /** roles.description holds 255 characters. */
    private static String shorten(String s) { return s.length() <= 255 ? s : s.substring(0, 252) + "..."; }
}
