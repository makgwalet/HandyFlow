package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencyInterviewControllerPermissionsTest {

    private String permissions(String method) {
        for (Method m : RecruitmentAgencyInterviewController.class.getDeclaredMethods()) {
            if (m.getName().equals(method)) return m.getAnnotation(PreAuthorize.class).value();
        }
        throw new AssertionError("No endpoint " + method);
    }

    @Test
    void everyEndpointIsGuarded() {
        for (Method m : RecruitmentAgencyInterviewController.class.getDeclaredMethods()) {
            if (java.lang.reflect.Modifier.isPublic(m.getModifiers())) assertThat(m.getAnnotation(PreAuthorize.class)).as(m.getName()).isNotNull();
        }
    }

    @Test
    void changingAnInterviewOrLoggingAMessageNeedsPlacementManage() {
        for (String name : Set.of("book", "reschedule", "done", "cancel", "noShow", "logMessage", "result", "sms", "invite")) {
            assertThat(permissions(name)).as(name).contains("RECRUITMENTAGENCY_PLACEMENT_MANAGE");
        }
    }

    @Test
    void whatWasSaidToACandidateNeedsCandidateRead() {
        assertThat(permissions("messages")).contains("RECRUITMENTAGENCY_CANDIDATE_READ");
        assertThat(permissions("forCandidate")).contains("RECRUITMENTAGENCY_CANDIDATE_READ");
    }
}
