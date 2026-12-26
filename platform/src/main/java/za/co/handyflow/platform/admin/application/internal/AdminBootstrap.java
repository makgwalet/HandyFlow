package za.co.handyflow.platform.admin.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.admin.domain.model.AdminAuditLog;
import za.co.handyflow.platform.admin.domain.model.AdminUser;
import za.co.handyflow.platform.admin.domain.repository.AdminAuditLogRepository;
import za.co.handyflow.platform.admin.domain.repository.AdminUserRepository;

import java.util.Locale;

/**
 * Creates the first platform owner at start-up from ADMIN_BOOTSTRAP_EMAIL and ADMIN_BOOTSTRAP_PASSWORD, only when no active admin exists.
 * That person must set up two-factor and then choose a new password before anything else works. With an active admin the variables are
 * ignored, so they cannot be used to take over a running platform. A bad value is logged and skipped; it never stops the server.
 */
@Slf4j
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final long LOCK_KEY = 4207151900L;   // any fixed number: two servers starting together take turns

    private final AdminUserRepository admins;
    private final AdminAuditLogRepository audit;
    private final PasswordEncoder encoder;
    private final JdbcTemplate jdbc;
    private final String email;
    private final String password;
    private final String name;

    public AdminBootstrap(AdminUserRepository admins, AdminAuditLogRepository audit, PasswordEncoder encoder, JdbcTemplate jdbc,
                          @Value("${handyflow.admin.bootstrap.email:}") String email,
                          @Value("${handyflow.admin.bootstrap.password:}") String password,
                          @Value("${handyflow.admin.bootstrap.name:}") String name) {
        this.admins = admins;
        this.audit = audit;
        this.encoder = encoder;
        this.jdbc = jdbc;
        this.email = email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
        this.password = password == null ? "" : password;
        this.name = name == null || name.isBlank() ? "Platform owner" : name.trim();
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (admins.existsByActiveTrue()) return;
        if (email.isEmpty() || password.isEmpty()) {
            log.warn("No active platform admin exists. Set ADMIN_BOOTSTRAP_EMAIL and ADMIN_BOOTSTRAP_PASSWORD and restart to create the first one.");
            return;
        }
        String problem = !email.contains("@") ? "ADMIN_BOOTSTRAP_EMAIL is not an e-mail address."
                : encoder.matches(password, AdminPasswordRules.SEEDED_HASH) ? "The old seeded password cannot be used."
                : AdminPasswordRules.problem(password, email);
        if (problem != null) {
            log.error("The first platform admin was not created: {}", problem);
            return;
        }
        jdbc.query("SELECT pg_advisory_xact_lock(?)", rs -> { }, LOCK_KEY);
        if (admins.existsByActiveTrue()) return;   // another server created it while this one waited
        if (admins.existsByEmail(email)) {
            log.error("The first platform admin was not created: a disabled admin already has that e-mail address. Use a different one.");
            return;
        }
        AdminUser admin = AdminUser.create(email, encoder.encode(password), name, "SUPERADMIN");
        admin.requirePasswordChange();
        admins.saveAndFlush(admin);
        audit.save(AdminAuditLog.create(admin.getId(), email, "ADMIN_BOOTSTRAPPED", "ADMIN_USER", admin.getId().toString(), name, null, null));
        log.warn("First platform admin created from the environment. Remove ADMIN_BOOTSTRAP_PASSWORD now; the person must choose a new password at first sign-in.");
    }
}
