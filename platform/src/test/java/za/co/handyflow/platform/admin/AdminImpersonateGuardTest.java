package za.co.handyflow.platform.admin;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Impersonation hands a platform person a view of a customer's data, so it has its own lock on top of the admin token filter. */
class AdminImpersonateGuardTest {

    private static String src() throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/admin/api/AdminAuthController.java"));
    }

    @Test void impersonateNeedsTheSuperadminRoleOnTheMethod() throws Exception {
        String s = src();
        int i = s.indexOf("@PostMapping(\"/impersonate\")");
        assertThat(i > 0).isTrue();
        String head = s.substring(i, s.indexOf("public ResponseEntity", i));
        assertThat(head.contains("@PreAuthorize(\"hasRole('SUPERADMIN')\")")).isTrue();
    }

    @Test void theAdminTokenFilterStillRequiresSuperadminAndAFullLogin() throws Exception {
        String f = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/admin/api/AdminJwtFilter.java"));
        assertThat(f.contains("!\"SUPERADMIN\".equals(role) || !\"AUTHENTICATED\".equals(state)")).isTrue();
    }
}
