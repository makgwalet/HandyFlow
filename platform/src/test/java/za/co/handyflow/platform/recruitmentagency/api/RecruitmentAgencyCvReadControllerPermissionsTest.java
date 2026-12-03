package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencyCvReadControllerPermissionsTest {

    @Test
    void readingACvNeedsTheSameRightAsOpeningIt() throws Exception {
        Method m = RecruitmentAgencyCvReadController.class.getDeclaredMethod("suggestions", java.util.UUID.class);
        String p = m.getAnnotation(PreAuthorize.class).value();
        assertThat(p).contains("RECRUITMENTAGENCY_CV").contains("RECRUITMENTAGENCY_ADMIN").doesNotContain("CANDIDATE_READ");
    }
}
