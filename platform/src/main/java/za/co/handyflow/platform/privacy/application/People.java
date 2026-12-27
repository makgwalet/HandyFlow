package za.co.handyflow.platform.privacy.application;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.List;
import java.util.UUID;

/** The owners of a company, and everybody else who holds PRIVACY_MANAGE. */
@Slf4j
@Component
@RequiredArgsConstructor
class People {

    private static final String OWNERS = " JOIN roles r ON r.id = ur.role_id AND r.system_key = 'OWNER' ";
    private static final String HOLDERS = " JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id AND p.name = 'PRIVACY_MANAGE' ";

    private final JdbcTemplate jdbc;
    private final EmailService email;

    boolean owner(UUID tenant, UUID person) { return ids(tenant, OWNERS).contains(person); }

    /** Somebody else who could be the second person. */
    boolean anotherThan(UUID tenant, UUID person) { return ids(tenant, HOLDERS).stream().anyMatch(i -> !i.equals(person)); }

    private List<UUID> ids(UUID tenant, String with) { return jdbc.queryForList("SELECT DISTINCT u.id FROM users u JOIN user_roles ur ON ur.user_id = u.id" + with + "WHERE u.tenant_id = ? AND u.status = 'ACTIVE'", UUID.class, tenant); }

    List<String> addresses(UUID tenant) {
        List<String> to = jdbc.queryForList("SELECT DISTINCT u.email FROM users u JOIN user_roles ur ON ur.user_id = u.id" + OWNERS + "WHERE u.tenant_id = ? AND u.status = 'ACTIVE' AND u.email IS NOT NULL ORDER BY 1", String.class, tenant);
        return !to.isEmpty() ? to : jdbc.queryForList("SELECT email FROM tenants WHERE id = ? AND email IS NOT NULL", String.class, tenant);
    }

    /** @param html escaped by the caller where a person typed it
     *  @return how many messages the mail server took */
    int tell(UUID tenant, String subject, String html, String button, String url) {
        int sent = 0;
        for (String to : addresses(tenant)) {
            try { email.sendNow(to, subject, EmailTemplates.internalMessage(subject, html, button, url), null, null); sent++; }
            catch (Exception e) { log.error("[Privacy] an owner could not be told ({}): {}", subject, e.getMessage()); }
        }
        return sent;
    }

    String company(UUID tenant) { return jdbc.queryForObject("SELECT name FROM tenants WHERE id = ?", String.class, tenant); }

    static HandyFlowException refuse(HttpStatus status, String code, String message) { return new HandyFlowException(message, status, code); }
}
