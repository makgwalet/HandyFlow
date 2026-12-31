package za.co.handyflow.platform.security.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.notifications.application.NotificationRequest;
import za.co.handyflow.platform.notifications.application.Recipient;
import za.co.handyflow.platform.notifications.application.TenantAdminRecipients;
import za.co.handyflow.platform.notifications.application.internal.NotificationService;
import za.co.handyflow.platform.notifications.domain.model.NotificationType;
import za.co.handyflow.platform.security.domain.model.DeviceActivationCode;
import za.co.handyflow.platform.security.domain.repository.GuardRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;

/** In a transaction of its own: the message about a locked code has to stay when the try is refused. Tells the supervisor who issued a replacement code that it was used, or that it is dead after five wrong tries. If that person has left, the company's usual security recipients. */
@Slf4j
@Component
@RequiredArgsConstructor
class DeviceReplacementNotifier {

    private final NotificationService notifications;
    private final TenantAdminRecipients admins;
    private final GuardRepository guards;
    private final JdbcTemplate jdbc;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void used(DeviceActivationCode code, String deviceName) {
        String name = nameOf(code);
        send(code, NotificationType.GUARD_DEVICE_REPLACED, "New phone for " + name,
                name + " activated a new phone" + (deviceName == null || deviceName.isBlank() ? "" : " (" + deviceName.trim() + ")") + " with the code you issued. The old phone is signed out. If this was not "
                        + name + ", revoke the phone at once under Guards, Devices.");
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void locked(DeviceActivationCode code) {
        String name = nameOf(code);
        send(code, NotificationType.GUARD_ACTIVATION_LOCKED, "Phone code locked for " + name,
                "Somebody entered a wrong code for " + name + " five times, so the code you issued no longer works. The guard's current phone is not changed. Speak to the guard before you issue a new code.");
    }

    private String nameOf(DeviceActivationCode code) { return guards.findByIdForAuth(code.getGuardId()).map(g -> g.getFullName()).orElse("a guard"); }

    private void send(DeviceActivationCode code, NotificationType type, String title, String message) {
        TenantId tenant = code.getTenantId();
        List<Recipient> to = jdbc.query("SELECT id, trim(concat_ws(' ', first_name, last_name)) AS name, email FROM users WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'",
                (rs, i) -> Recipient.user(rs.getObject("id", java.util.UUID.class), rs.getString("name"), rs.getString("email"), null), code.getCreatedBy(), tenant.getValue());
        if (to.isEmpty()) to = SecurityRecipients.forAlerts(admins, tenant);
        if (to.isEmpty()) { log.warn("[Security] Nobody to tell about the replacement code of guard={}", code.getGuardId()); return; }
        notifications.send(NotificationRequest.builder().tenantId(tenant).type(type).title(title).message(message)
                .actionUrl("/security/guards/" + code.getGuardId()).sourceModule("security").sourceEntityId(code.getGuardId().toString()).recipients(to).build());
    }
}
