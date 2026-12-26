package za.co.handyflow.platform.admin;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Impersonation hands a platform person a view of a customer's data, so it has its own lock on top of the admin token filter. */
class AdminImpersonateGuardTest {

    @Test void impersonateNeedsItsOwnAuthorityOnTheMethod() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/admin/api/AdminAuthController.java"));
        int i = s.indexOf("@PostMapping(\"/impersonate\")");
        assertThat(i > 0).isTrue();
        String head = s.substring(i, s.indexOf("public ResponseEntity", i));
        assertThat(head.contains("@PreAuthorize(\"hasAuthority('ADMIN_TENANT_IMPERSONATE')\")")).isTrue();
    }

    @Test void everyRouteNotNamedAsASignInStepNeedsAFinishedSignIn() throws Exception {
        String f = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/admin/api/AdminJwtFilter.java"));
        assertThat(f).contains("default -> State.AUTHENTICATED;").contains("session.state() != required(request.getRequestURI())");
    }
}
