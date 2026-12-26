package za.co.handyflow.platform.identity;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import za.co.handyflow.platform.identity.domain.model.UserInvitation;
import za.co.handyflow.platform.identity.dto.request.RegistrationRequest;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.List;
import java.util.UUID;

/** What the tests of accounts and access need: companies with an owner, and people in them with a password. */
public final class TwoCompanies {

    public static final String PASSWORD = "a long password";

    private TwoCompanies() {}

    public static AuthResponse company(Registration registration, LegalDocuments legal) {
        String word = "c" + UUID.randomUUID().toString().substring(0, 8);
        return registration.register(new RegistrationRequest("Owner " + word, word + "@example.com", PASSWORD, word, null, "OTHER", "1", List.of(),
                legal.current().stream().map(LegalDocuments.Document::id).toList(), null, null), null).session();
    }

    /** A person who confirmed the address, with the role EMPLOYEE, which is made when it is missing. The hash is as it is after an invitation was accepted. */
    public static UUID person(JdbcTemplate jdbc, UUID tenant, String email, String hash, boolean confirmed) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name, status, email_verified) VALUES (?, ?, ?, ?, 'Sipho', 'Dlamini', 'ACTIVE', ?)", id, tenant, email, hash, confirmed);
        role(jdbc, tenant, "EMPLOYEE");
        jdbc.update("INSERT INTO user_roles (user_id, role_id) SELECT ?, id FROM roles WHERE tenant_id = ? AND name = 'EMPLOYEE'", id, tenant);
        return id;
    }

    public static UUID role(JdbcTemplate jdbc, UUID tenant, String name, String... permissions) {
        jdbc.update("INSERT INTO roles (id, tenant_id, name) VALUES (gen_random_uuid(), ?, ?) ON CONFLICT DO NOTHING", tenant, name);
        UUID id = jdbc.queryForObject("SELECT id FROM roles WHERE tenant_id = ? AND name = ?", UUID.class, tenant, name);
        for (String p : permissions) jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions WHERE name = ? ON CONFLICT DO NOTHING", id, p);
        return id;
    }

    /** Acts as this person with the rights they have now, as the filter does with a token. */
    public static void as(JdbcTemplate jdbc, UUID tenant, UUID user) {
        List<String> rights = jdbc.queryForList("SELECT DISTINCT p.name FROM user_roles ur JOIN role_permissions rp ON rp.role_id = ur.role_id JOIN permissions p ON p.id = rp.permission_id WHERE ur.user_id = ?", String.class, user);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(user.toString(), null, rights.stream().map(SimpleGrantedAuthority::new).toList()));
        TenantContext.setTenantId(tenant.toString());
        TenantContext.setUserId(user.toString());
        TenantContext.setUserName("Test Person");
    }

    public static void nobody() { SecurityContextHolder.clearContext(); TenantContext.clear(); }

    static String hash(String token) { return UserInvitation.hashToken(token); }
}
