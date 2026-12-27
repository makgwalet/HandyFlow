package za.co.handyflow.platform.admin.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.admin.domain.model.AdminRole;
import za.co.handyflow.platform.admin.domain.model.AdminUser;
import za.co.handyflow.platform.admin.domain.repository.AdminUserRepository;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** Adds and switches off HandyFlow staff. Without a second person nobody can approve a price or an emergency. */
@Service
@RequiredArgsConstructor
public class AdminStaff {

    private final AdminUserRepository admins;
    private final PasswordEncoder encoder;
    private final JdbcTemplate jdbc;
    private final PlatformStaffFacade staff;

    /** The new person sets up two-factor and chooses a password of their own before anything else works. */
    @Transactional
    public UUID add(UUID me, String myEmail, String email, String name, String role, String firstPassword) {
        String mail = email == null ? "" : email.strip().toLowerCase(Locale.ROOT), full = name == null ? "" : name.strip();
        if (!mail.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+") || mail.length() > 255) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Enter a valid email address.");
        if (full.isEmpty() || full.length() > 255) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Enter the person's name.");
        if (Arrays.stream(AdminRole.values()).noneMatch(r -> r.name().equals(role))) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", "Choose a role.");
        String problem = AdminPasswordRules.problem(firstPassword, mail);
        if (problem != null) throw refuse(HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED", problem);
        if (admins.existsByEmail(mail)) throw refuse(HttpStatus.CONFLICT, "ALREADY_EXISTS", "Somebody has this address already.");
        AdminUser a = AdminUser.create(mail, encoder.encode(firstPassword), full, role);
        a.requirePasswordChange();
        admins.saveAndFlush(a);
        staff.audit(me, myEmail, "ADMIN_ADDED", "ADMIN_USER", a.getId().toString(), full, Map.of("email", mail, "role", role));
        staff.tell("STAFF", full + " was added to the HandyFlow staff", "Role " + role + ", added by " + myEmail + ".", null);
        return a.getId();
    }

    @Transactional
    public void switchOff(UUID me, String myEmail, UUID person) {
        if (me.equals(person)) throw refuse(HttpStatus.CONFLICT, "NOT_YOURSELF", "You cannot switch off your own account.");
        int n = jdbc.update("UPDATE admin_users SET active = FALSE, updated_at = now() WHERE id = ? AND active AND id <> ?", person, PlatformStaffFacade.SYSTEM_ID);
        if (n == 0) throw refuse(HttpStatus.NOT_FOUND, "NOT_FOUND", "Admin not found");
        jdbc.update("UPDATE admin_impersonation_sessions SET state = 'ENDED', ended_at = now(), ended_by = ? WHERE admin_user_id = ? AND state = 'OPEN'", myEmail, person);
        staff.audit(me, myEmail, "ADMIN_SWITCHED_OFF", "ADMIN_USER", person.toString(), null, null);
    }

    private static HandyFlowException refuse(HttpStatus status, String code, String message) { return new HandyFlowException(message, status, code); }
}
