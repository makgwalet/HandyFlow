package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencyFeedbackControllerPermissionsTest {

    private String permissions(String method) {
        for (Method m : RecruitmentAgencyFeedbackController.class.getDeclaredMethods()) {
            if (m.getName().equals(method)) return m.getAnnotation(PreAuthorize.class).value();
        }
        throw new AssertionError("No endpoint " + method);
    }

    @Test
    void readingNeedsTheCandidatePermissionAndRecordingNeedsPlacementManage() {
        assertThat(permissions("list")).contains("RECRUITMENTAGENCY_CANDIDATE_READ").contains("RECRUITMENTAGENCY_ADMIN");
        assertThat(permissions("record")).contains("RECRUITMENTAGENCY_PLACEMENT_MANAGE").contains("RECRUITMENTAGENCY_ADMIN").doesNotContain("CANDIDATE_READ");
    }
}
