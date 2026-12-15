package za.co.handyflow.platform.bookingagency;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The customer's private link (BA-25) has no login, so everything here is about not opening more than intended. Checked by reading the
 * sources (no Spring, no database): the public controller stays under a path SecurityConfig already permits and nowhere else, it never reaches
 * a staff service, and the service looks at the shape of the key before it touches the database.
 */
class SelfServiceSecurityTest {

    private static final Path MODULE = Path.of("src/main/java/za/co/handyflow/platform/bookingagency");
    private static final Path SECURITY = Path.of("src/main/java/za/co/handyflow/platform/config/SecurityConfig.java");
    private static final String PREFIX = "/api/v1/public/booking-manage/agency/";

    private static String read(Path p) throws IOException { return Files.readString(p); }

    @Test
    void the_public_controller_stays_under_the_permitted_path_and_has_no_staff_checks() throws IOException {
        String src = read(MODULE.resolve("api/PublicAgencyBookingController.java"));
        Matcher m = Pattern.compile("@(?:Get|Post|Put|Delete|Patch)Mapping\\(\"([^\"]+)\"").matcher(src);
        int n = 0;
        while (m.find()) { n++; assertTrue(m.group(1).startsWith(PREFIX), "outside the permitted prefix: " + m.group(1)); }
        assertTrue(n == 4, "expected view, cancel, slots and move, found " + n);
        assertFalse(src.contains("@PreAuthorize"), "a public controller must not pretend to check a staff permission");
        assertFalse(src.contains("TenantContext."), "the key names the business; no tenant from the request");
    }

    @Test
    void security_config_permits_the_prefix_the_controller_uses() throws IOException {
        if (!Files.exists(SECURITY)) return; // not present in a trimmed checkout
        assertTrue(read(SECURITY).contains("\"/api/v1/public/booking-manage/**\""), "SecurityConfig no longer permits /api/v1/public/booking-manage/**: the customer links would answer 401");
    }

    @Test
    void no_other_booking_agency_controller_is_public() throws IOException {
        try (var files = Files.list(MODULE.resolve("api"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                if (f.getFileName().toString().equals("PublicAgencyBookingController.java")) continue;
                assertFalse(read(f).contains("/public/"), f.getFileName() + " declares a public path");
            }
        }
    }

    @Test
    void the_service_checks_the_key_shape_first_and_never_answers_why_a_link_failed() throws IOException {
        String src = read(MODULE.resolve("application/internal/BookingAgencySelfService.java"));
        int find = src.indexOf("private Found find(String token)");
        assertTrue(find > 0);
        String body = src.substring(find, src.indexOf("private boolean can(", find));
        assertTrue(body.indexOf("looksLikeToken") > 0 && body.indexOf("looksLikeToken") < body.indexOf("findByManageToken"), "the key shape must be checked before the lookup");
        assertTrue(body.contains("hasModuleFor") && body.contains("isCustomerSelfService") && body.contains("findActiveById"));
        assertTrue(count(body, "HttpStatus.FORBIDDEN") + count(body, "HttpStatus.UNAUTHORIZED") == 0, "every bad link must answer not found");
        // every public action is rate limited per key and goes through the same changeable check
        for (String action : new String[]{"cancel(String token", "slots(String token", "move(String token"}) {
            String method = src.substring(src.indexOf(action), src.indexOf("\n    }\n", src.indexOf(action)));
            assertTrue(method.contains("rateLimiter.tryConsume"), action + " is not rate limited");
            assertTrue(method.contains("requireChangeable"), action + " skips the cut-off check");
        }
    }

    @Test
    void removing_a_customers_data_also_removes_their_link_key() throws IOException {
        String src = read(MODULE.resolve("application/internal/BookingAgencyPrivacyService.java"));
        assertTrue(src.contains("manage_token = NULL"), "a removed customer's link must stop working");
    }

    private static int count(String s, String what) {
        int c = 0;
        for (int i = s.indexOf(what); i >= 0; i = s.indexOf(what, i + 1)) c++;
        return c;
    }
}
