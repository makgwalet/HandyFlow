package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencyMatchingControllerPermissionsTest {

    @Test
    void matchesNeedCandidateReadLikeEveryOtherCandidateListing() {
        for (Method m : RecruitmentAgencyMatchingController.class.getDeclaredMethods()) {
            if (m.getName().equals("matches")) {
                assertThat(m.getAnnotation(PreAuthorize.class).value()).contains("RECRUITMENTAGENCY_CANDIDATE_READ");
                return;
            }
        }
        throw new AssertionError("No matches endpoint");
    }
}
