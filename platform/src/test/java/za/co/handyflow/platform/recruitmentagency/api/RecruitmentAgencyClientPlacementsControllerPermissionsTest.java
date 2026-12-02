package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencyClientPlacementsControllerPermissionsTest {

    @Test
    void placementsAreReadWithTheSamePermissionAsTheRestOfTheClientPage() {
        for (Method m : RecruitmentAgencyClientPlacementsController.class.getDeclaredMethods()) {
            if (m.getName().equals("placements")) {
                assertThat(m.getAnnotation(PreAuthorize.class).value()).contains("RECRUITMENTAGENCY_READ").doesNotContain("CANDIDATE_READ");
                return;
            }
        }
        throw new AssertionError("No placements endpoint");
    }
}
