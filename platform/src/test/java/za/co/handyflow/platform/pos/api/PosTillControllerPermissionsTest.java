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

/** Anyone who can read POS may list tills; only an administrator adds, changes or switches them. */
class PosTillControllerPermissionsTest {

    @Test
    void theTillRouteListAndTheirAuthoritiesAreExactlyThis() {
        Map<String, String> actual = new TreeMap<>();
        for (Method m : PosTillController.class.getDeclaredMethods()) {
            String route = null;
            if (m.isAnnotationPresent(GetMapping.class))  route = "GET "  + path(m.getAnnotation(GetMapping.class).value());
            if (m.isAnnotationPresent(PostMapping.class)) route = "POST " + path(m.getAnnotation(PostMapping.class).value());
            if (m.isAnnotationPresent(PutMapping.class))  route = "PUT "  + path(m.getAnnotation(PutMapping.class).value());
            if (route == null) continue;
            PreAuthorize pa = m.getAnnotation(PreAuthorize.class);
            actual.put(route, pa == null ? "(none)" : pa.value());
        }
        assertThat(actual).containsExactlyInAnyOrderEntriesOf(Map.of(
                "GET ", "hasAuthority('POS_READ')",
                "POST ", "hasAuthority('POS_ADMIN')",
                "PUT /{id}", "hasAuthority('POS_ADMIN')",
                "POST /multi-till", "hasAuthority('POS_ADMIN')"));
    }

    private static String path(String[] v) { return v.length == 0 ? "" : v[0]; }
}
