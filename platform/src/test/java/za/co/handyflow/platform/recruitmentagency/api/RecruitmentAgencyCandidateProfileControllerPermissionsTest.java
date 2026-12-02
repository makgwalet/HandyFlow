package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencyCandidateProfileControllerPermissionsTest {

    private static PreAuthorize on(String method) {
        for (Method m : RecruitmentAgencyCandidateProfileController.class.getDeclaredMethods())
            if (m.getName().equals(method)) return m.getAnnotation(PreAuthorize.class);
        throw new AssertionError("No method " + method);
    }

    @Test
    void viewingNeedsCandidateReadAsEveryOtherCandidateListingDoes() {
        assertThat(on("profile").value()).contains("RECRUITMENTAGENCY_CANDIDATE_READ").doesNotContain("RECRUITMENTAGENCY_READ'");
    }

    @Test
    void savingNeedsManage() {
        assertThat(on("update").value()).contains("RECRUITMENTAGENCY_MANAGE").doesNotContain("CANDIDATE_READ");
    }
}
