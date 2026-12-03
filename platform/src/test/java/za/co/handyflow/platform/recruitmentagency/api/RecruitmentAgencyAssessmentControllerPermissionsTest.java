package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/** Assessments hold background checks and psychometrics: reading needs the candidate permission, writing needs manage. */
class RecruitmentAgencyAssessmentControllerPermissionsTest {

    private String permissions(String method) {
        for (Method m : RecruitmentAgencyAssessmentController.class.getDeclaredMethods()) {
            if (m.getName().equals(method)) return m.getAnnotation(PreAuthorize.class).value();
        }
        throw new AssertionError("No endpoint " + method);
    }

    @Test
    void everyEndpointIsProtected() {
        for (Method m : RecruitmentAgencyAssessmentController.class.getDeclaredMethods()) {
            if (m.isSynthetic() || !java.lang.reflect.Modifier.isPublic(m.getModifiers())) continue;
            assertThat(m.getAnnotation(PreAuthorize.class)).as(m.getName()).isNotNull();
        }
    }

    @Test
    void readingAndDownloadingNeedTheCandidatePermission() {
        for (String m : new String[] { "list", "downloadFile" }) {
            assertThat(permissions(m)).as(m).contains("RECRUITMENTAGENCY_CANDIDATE_READ").contains("RECRUITMENTAGENCY_ADMIN").doesNotContain("RECRUITMENTAGENCY_READ'");
        }
    }

    @Test
    void writingNeedsManage() {
        for (String m : new String[] { "create", "update", "uploadFile" }) {
            assertThat(permissions(m)).as(m).contains("RECRUITMENTAGENCY_MANAGE").contains("RECRUITMENTAGENCY_ADMIN").doesNotContain("CANDIDATE_READ");
        }
    }
}
