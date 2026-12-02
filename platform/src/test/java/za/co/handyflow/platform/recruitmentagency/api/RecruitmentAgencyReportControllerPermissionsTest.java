package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/** The dashboard and reports only read, so anyone with access to the module may see them, and nothing here changes data. */
class RecruitmentAgencyReportControllerPermissionsTest {

    @Test
    void everyEndpointIsReadOnlyAndGuarded() {
        int seen = 0;
        for (Method m : RecruitmentAgencyReportController.class.getDeclaredMethods()) {
            if (m.getDeclaringClass() != RecruitmentAgencyReportController.class || m.isSynthetic()) continue;
            assertThat(m.isAnnotationPresent(GetMapping.class)).as(m.getName() + " is a GET").isTrue();
            PreAuthorize p = m.getAnnotation(PreAuthorize.class);
            assertThat(p).as(m.getName() + " has a permission check").isNotNull();
            assertThat(p.value()).contains("RECRUITMENTAGENCY_READ");
            seen++;
        }
        assertThat(seen).isEqualTo(7);
    }
}
