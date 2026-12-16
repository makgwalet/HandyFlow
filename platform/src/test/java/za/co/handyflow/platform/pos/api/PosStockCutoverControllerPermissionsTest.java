package za.co.handyflow.platform.pos.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.TreeMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Moving stock between systems is an administrator's decision: every cut-over route needs POS_ADMIN. */
class PosStockCutoverControllerPermissionsTest {

    @Test
    void everyCutoverRouteNeedsPosAdmin_andTheRouteListIsExactlyThis() {
        Map<String, String> actual = new TreeMap<>();
        for (Method m : PosStockCutoverController.class.getDeclaredMethods()) {
            String route = null;
            if (m.isAnnotationPresent(GetMapping.class)) route = "GET " + m.getAnnotation(GetMapping.class).value()[0];
            if (m.isAnnotationPresent(PostMapping.class)) route = "POST " + m.getAnnotation(PostMapping.class).value()[0];
            if (route == null) continue;
            PreAuthorize pa = m.getAnnotation(PreAuthorize.class);
            actual.put(route, pa == null ? "(none)" : pa.value());
        }
        assertThat(actual).containsExactlyInAnyOrderEntriesOf(Map.of(
                "GET /report", "hasAuthority('POS_ADMIN')",
                "POST /copy-balances", "hasAuthority('POS_ADMIN')",
                "POST /switch", "hasAuthority('POS_ADMIN')",
                "POST /revert", "hasAuthority('POS_ADMIN')"));
    }
}
