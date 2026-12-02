package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencySavedSearchControllerPermissionsTest {

    private String permissions(String method) {
        for (Method m : RecruitmentAgencySavedSearchController.class.getDeclaredMethods()) {
            if (m.getName().equals(method)) return m.getAnnotation(PreAuthorize.class).value();
        }
        throw new AssertionError("No endpoint " + method);
    }

    @Test
    void anyoneWhoCanSeeCandidatesCanUseTheSavedSearches() {
        assertThat(permissions("list")).contains("RECRUITMENTAGENCY_CANDIDATE_READ");
    }

    @Test
    void savingAndDeletingNeedPlacementManage() {
        assertThat(permissions("save")).contains("RECRUITMENTAGENCY_PLACEMENT_MANAGE").doesNotContain("CANDIDATE_READ");
        assertThat(permissions("delete")).contains("RECRUITMENTAGENCY_PLACEMENT_MANAGE").doesNotContain("CANDIDATE_READ");
    }
}
