package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencyTimelineControllerPermissionsTest {

    @Test
    void theTimelineNeedsTheCandidatePermission() {
        for (Method m : RecruitmentAgencyTimelineController.class.getDeclaredMethods()) {
            PreAuthorize p = m.getAnnotation(PreAuthorize.class);
            if (p == null) continue;
            assertThat(p.value()).contains("RECRUITMENTAGENCY_CANDIDATE_READ").contains("RECRUITMENTAGENCY_ADMIN");
        }
        assertThat(RecruitmentAgencyTimelineController.class.getDeclaredMethods()).anyMatch(m -> m.isAnnotationPresent(PreAuthorize.class));
    }
}
