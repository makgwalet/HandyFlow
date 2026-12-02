package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The application endpoints are guarded by recruitment permissions; changing a pipeline needs the placement permission. */
class RecruitmentAgencyApplicationControllerPermissionsTest {

    private static List<Method> endpoints() {
        List<Method> out = new ArrayList<>();
        for (Method m : RecruitmentAgencyApplicationController.class.getDeclaredMethods()) {
            if (m.isAnnotationPresent(GetMapping.class) || m.isAnnotationPresent(PostMapping.class) || m.isAnnotationPresent(PutMapping.class)) out.add(m);
        }
        return out;
    }

    @Test
    void everyEndpointIsGuardedByARecruitmentPermission() {
        assertThat(endpoints()).hasSize(5);
        for (Method m : endpoints()) {
            PreAuthorize p = m.getAnnotation(PreAuthorize.class);
            assertThat(p).as(m.getName()).isNotNull();
            assertThat(p.value()).as(m.getName()).contains("RECRUITMENTAGENCY_").doesNotContain("USER_");
        }
    }

    @Test
    void changingAnApplicationNeedsThePlacementPermission() {
        for (Method m : endpoints()) {
            if (m.getName().equals("list")) continue;
            assertThat(m.getAnnotation(PreAuthorize.class).value()).as(m.getName()).contains("RECRUITMENTAGENCY_PLACEMENT_MANAGE");
        }
    }
}
