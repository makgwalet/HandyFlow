package za.co.handyflow.platform.pos.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

class PosLoyaltyControllerPermissionsTest {

    @Test
    void theLoyaltyRoutesAndTheirAuthoritiesAreExactlyThis() {
        Map<String, String> actual = new TreeMap<>();
        for (Method m : PosLoyaltyController.class.getDeclaredMethods()) {
            String route = null;
            if (m.isAnnotationPresent(GetMapping.class))  route = "GET "  + path(m.getAnnotation(GetMapping.class).value());
            if (m.isAnnotationPresent(PostMapping.class)) route = "POST " + path(m.getAnnotation(PostMapping.class).value());
            if (m.isAnnotationPresent(PutMapping.class))  route = "PUT "  + path(m.getAnnotation(PutMapping.class).value());
            if (route == null) continue;
            PreAuthorize pa = m.getAnnotation(PreAuthorize.class);
            actual.put(route, pa == null ? "(none)" : pa.value());
        }
        assertThat(actual).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                Map.entry("GET /settings", "hasAnyAuthority('POS_READ', 'POS_ADMIN', 'POS_LOYALTY_ADMIN')"),
                Map.entry("PUT /settings", "hasAuthority('POS_LOYALTY_ADMIN')"),
                Map.entry("POST /members", "hasAuthority('POS_SELL')"),
                Map.entry("GET /members", "hasAnyAuthority('POS_LOYALTY_ADMIN', 'POS_MANAGE', 'POS_ADMIN')"),
                Map.entry("GET /members/{customerId}", "hasAuthority('POS_READ')"),
                Map.entry("POST /members/{customerId}/withdraw", "hasAuthority('POS_LOYALTY_ADMIN')"),
                Map.entry("GET /members/{customerId}/points", "hasAuthority('POS_READ')"),
                Map.entry("POST /earn/{saleId}", "hasAuthority('POS_LOYALTY_ADMIN')"),
                Map.entry("POST /reverse/refund/{refundId}", "hasAuthority('POS_LOYALTY_ADMIN')"),
                Map.entry("POST /reverse/void/{saleId}", "hasAuthority('POS_LOYALTY_ADMIN')"),
                Map.entry("GET /report", "hasAnyAuthority('POS_LOYALTY_ADMIN', 'POS_MANAGE', 'POS_ADMIN')")));
    }

    private static String path(String[] v) { return v.length == 0 ? "" : v[0]; }
}
