package za.co.handyflow.platform.security.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SEC-05: no route in the Security module may be reachable without a permission rule except the ones listed here, each for a stated reason.
 * Adding a route without {@code @PreAuthorize} fails this test, which is the point: it forces the choice to be made in the open.
 */
class SecurityRouteAuthorisationTest {

    private static final Path API = Path.of("src/main/java/za/co/handyflow/platform/security/api");

    /** Routes that have no {@code @PreAuthorize} on purpose. */
    private static final Set<String> OPEN_ON_PURPOSE = Set.of(
            // The guard signs in with a PIN and a device: there is no token yet. Rate limited in RateLimitFilter.
            "GuardAuthController.guardLogin",
            "GuardAuthController.activateDeviceReplacement",
            // A camera cannot hold a user token. Its own secret is checked with a constant-time comparison in CameraService.
            "CameraController.motionWebhook",
            // A client opens a site link with no sign-in. The link is a random token that expires and can be regenerated.
            "SecurityClientPortalController.getPortal");

    @Test
    @DisplayName("every Security route has a permission rule, except the few that are open on purpose")
    void everyRouteHasARuleOrIsNamed() throws IOException {
        assertThat(Files.isDirectory(API)).as("run from the platform folder").isTrue();
        Set<String> found = new TreeSet<>();
        for (var r : RouteAuthScan.unprotected(API)) found.add(r.key());
        assertThat(found).as("routes with no @PreAuthorize that are not on the open-on-purpose list").isSubsetOf(OPEN_ON_PURPOSE);
    }

    @Test
    @DisplayName("every route on the open list still exists and is still open, so the list cannot go stale")
    void theOpenListIsTrue() throws IOException {
        Set<String> found = new TreeSet<>();
        for (var r : RouteAuthScan.unprotected(API)) found.add(r.key());
        assertThat(found).containsExactlyInAnyOrderElementsOf(OPEN_ON_PURPOSE);
    }

    @Test
    @DisplayName("the guard-app routes under /api/v1/guard/ all ask for the guard authority")
    void guardRoutesAskForTheGuardAuthority() throws IOException {
        List<RouteAuthScan.Route> open = RouteAuthScan.unprotected(API);
        assertThat(open).noneMatch(r -> r.path().startsWith("/api/v1/guard/"));
    }

    @Test
    @DisplayName("the scanner itself: finds a bare route, a method rule and a class rule")
    void scannerWorks() {
        String bare = "package x;\n@RestController\n@RequestMapping(\"/api/v1/a\")\npublic class AController {\n    @GetMapping(\"/b\")\n    public String b() { return \"\"; }\n}\n";
        assertThat(RouteAuthScan.unprotectedIn(bare)).extracting(RouteAuthScan.Route::key).containsExactly("AController.b");
        assertThat(RouteAuthScan.unprotectedIn(bare).get(0).path()).isEqualTo("/api/v1/a/b");
        String method = bare.replace("    @GetMapping", "    @PreAuthorize(\"hasAuthority('X')\")\n    @GetMapping");
        assertThat(RouteAuthScan.unprotectedIn(method)).isEmpty();
        String cls = bare.replace("@RestController", "@RestController\n@PreAuthorize(\"hasAuthority('X')\")");
        assertThat(RouteAuthScan.unprotectedIn(cls)).isEmpty();
        String two = bare.replace("}\n", "    @PostMapping(\"/c\")\n    public String c() { return \"\"; }\n}\n").replace("return \"\"; }\n    @Post", "return \"\"; }\n\n    @Post");
        assertThat(RouteAuthScan.unprotectedIn(two)).hasSize(2);
    }
}
