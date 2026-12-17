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

/** Looking a card up needs only POS_SELL; activating and cancelling need POS_CARD_ISSUE; settings need POS_ADMIN. No route issues a card on its own. */
class PosCardControllerPermissionsTest {

    @Test
    void theCardRoutesAndTheirAuthoritiesAreExactlyThis() {
        Map<String, String> actual = new TreeMap<>();
        for (Method m : PosCardController.class.getDeclaredMethods()) {
            String route = null;
            if (m.isAnnotationPresent(GetMapping.class))  route = "GET "  + path(m.getAnnotation(GetMapping.class).value());
            if (m.isAnnotationPresent(PostMapping.class)) route = "POST " + path(m.getAnnotation(PostMapping.class).value());
            if (m.isAnnotationPresent(PutMapping.class))  route = "PUT "  + path(m.getAnnotation(PutMapping.class).value());
            if (route == null) continue;
            PreAuthorize pa = m.getAnnotation(PreAuthorize.class);
            actual.put(route, pa == null ? "(none)" : pa.value());
        }
        assertThat(actual).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                Map.entry("GET /settings", "hasAnyAuthority('POS_READ', 'POS_ADMIN')"),
                Map.entry("PUT /settings", "hasAuthority('POS_ADMIN')"),
                Map.entry("POST /lookup", "hasAuthority('POS_SELL')"),
                Map.entry("GET /{id}", "hasAnyAuthority('POS_CARD_ISSUE', 'POS_CARD_ADJUST', 'POS_MANAGE', 'POS_ADMIN')"),
                Map.entry("POST /{id}/activate", "hasAuthority('POS_CARD_ISSUE')"),
                Map.entry("POST /{id}/cancel", "hasAuthority('POS_CARD_ISSUE')"),
                Map.entry("POST /sell", "hasAuthority('POS_CARD_ISSUE')"),
                Map.entry("POST /store-credit/{refundId}", "hasAuthority('POS_CARD_ISSUE')"),
                Map.entry("GET /store-credit/waiting", "hasAuthority('POS_CARD_ISSUE')"),
                Map.entry("POST /expire-due", "hasAuthority('POS_CARD_ISSUE')"),
                Map.entry("POST /{id}/reissue", "hasAuthority('POS_CARD_ADJUST')"),
                Map.entry("GET /liability", "hasAnyAuthority('POS_CARD_ISSUE', 'POS_CARD_ADJUST', 'POS_MANAGE', 'POS_ADMIN')"),
                Map.entry("POST /{id}/adjustments", "hasAuthority('POS_CARD_ADJUST')"),
                Map.entry("GET /adjustments", "hasAuthority('POS_CARD_ADJUST')"),
                Map.entry("POST /adjustments/{adjustmentId}/approve", "hasAuthority('POS_CARD_ADJUST')"),
                Map.entry("POST /adjustments/{adjustmentId}/reject", "hasAuthority('POS_CARD_ADJUST')"),
                Map.entry("GET /{id}/slip", "hasAuthority('POS_CARD_ISSUE')")));
    }

    private static String path(String[] v) { return v.length == 0 ? "" : v[0]; }
}
