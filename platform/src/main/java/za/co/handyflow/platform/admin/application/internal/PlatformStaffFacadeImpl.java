package za.co.handyflow.platform.admin.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.admin.domain.model.AdminAuditLog;
import za.co.handyflow.platform.admin.domain.repository.AdminAuditLogRepository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
class PlatformStaffFacadeImpl implements PlatformStaffFacade {

    private final AdminNotificationService notifications;
    private final AdminAuditLogRepository audit;
    private final JdbcTemplate jdbc;

    @Override
    public void tell(String type, String title, String body, UUID tenantId) {
        List<Map<String, Object>> t = tenantId == null ? List.of() : jdbc.queryForList("SELECT name, slug FROM tenants WHERE id = ?", tenantId);
        notifications.notify(type, title.length() > 200 ? title.substring(0, 200) : title, body, tenantId,
                t.isEmpty() ? null : (String) t.get(0).get("name"), t.isEmpty() ? null : (String) t.get(0).get("slug"), null);
    }

    @Override
    public void audit(UUID adminId, String adminEmail, String action, String targetType, String targetId, String targetName, Map<String, Object> details) {
        audit.save(AdminAuditLog.create(adminId, adminEmail, action, targetType, targetId, targetName, details == null ? null : AdminAuthService.json(details), null));
    }

    @Override
    public int peopleWhoMayApproveMoney() {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM admin_users WHERE active AND role IN ('SUPERADMIN', 'FINANCE')", Integer.class);
        return n == null ? 0 : n;
    }
}
