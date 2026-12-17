package za.co.handyflow.platform.supplychain.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.lang.reflect.Method;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/** Every stock count route and the permissions that open it. A new route fails this test until it is added here, on purpose. */
class ScmStockCountControllerPermissionsTest {

    private static final String READ = "SCM_ADMIN,SCM_COUNT,SCM_READ,SCM_VARIANCE_APPROVE";
    private static final String COUNT = "SCM_ADMIN,SCM_COUNT";
    private static final String APPROVE = "SCM_ADMIN,SCM_VARIANCE_APPROVE";

    private static final Map<String, String> EXPECTED = new TreeMap<>(Map.ofEntries(
            Map.entry("GET ", READ),
            Map.entry("GET /review", APPROVE),
            Map.entry("GET /investigate", APPROVE),
            Map.entry("GET /policy", READ),
            Map.entry("PUT /policy", APPROVE),
            Map.entry("GET /{id}", READ),
            Map.entry("POST ", COUNT),
            Map.entry("PUT /{id}/counts", COUNT),
            Map.entry("POST /{id}/submit", COUNT),
            Map.entry("POST /{id}/cancel", COUNT),
            Map.entry("POST /lines/{lineId}/approve", APPROVE),
            Map.entry("POST /lines/{lineId}/reject", APPROVE)));

    private static final Pattern AUTHORITY = Pattern.compile("'([A-Z][A-Z0-9_]*)'");

    /** The constants in the controller are private; read the annotation value, which holds the expanded text. */
    private static String authorities(Method m) {
        PreAuthorize pa = m.getAnnotation(PreAuthorize.class);
        if (pa == null) return "(none)";
        Matcher mt = AUTHORITY.matcher(pa.value());
        List<String> out = new ArrayList<>();
        while (mt.find()) out.add(mt.group(1));
        Collections.sort(out);
        return String.join(",", out);
    }

    private static Optional<String> route(Method m) {
        String verb, path;
        if (m.isAnnotationPresent(GetMapping.class))       { verb = "GET";  path = first(m.getAnnotation(GetMapping.class).value()); }
        else if (m.isAnnotationPresent(PostMapping.class)) { verb = "POST"; path = first(m.getAnnotation(PostMapping.class).value()); }
        else if (m.isAnnotationPresent(PutMapping.class))  { verb = "PUT";  path = first(m.getAnnotation(PutMapping.class).value()); }
        else return Optional.empty();
        return Optional.of(verb + " " + path);
    }

    private static String first(String[] v) { return v.length == 0 ? "" : v[0]; }

    @Test
    void everyRouteNeedsTheDocumentedPermission_andNoRouteIsMissingFromTheTable() {
        Map<String, String> actual = new TreeMap<>();
        for (Method m : ScmStockCountController.class.getDeclaredMethods()) route(m).ifPresent(r -> actual.put(r, authorities(m)));
        assertThat(actual).isEqualTo(EXPECTED);
    }

    @Test
    void noRouteIsOpenToEveryoneWhoIsSignedIn() {
        for (Method m : ScmStockCountController.class.getDeclaredMethods()) {
            if (route(m).isPresent()) assertThat(authorities(m)).as(m.getName()).isNotEqualTo("(none)");
        }
    }

    @Test
    void nobodyCanApproveWithoutTheApprovePermission() {
        for (Method m : ScmStockCountController.class.getDeclaredMethods()) {
            if (m.getName().equals("approve") || m.getName().equals("reject")) {
                assertThat(authorities(m)).isEqualTo(APPROVE);
                assertThat(authorities(m)).doesNotContain("SCM_COUNT").doesNotContain("SCM_READ");
            }
        }
    }
}
