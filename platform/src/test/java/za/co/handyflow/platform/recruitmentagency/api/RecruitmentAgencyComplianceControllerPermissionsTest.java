package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The agreement, consent and settings endpoints are guarded by recruitment permissions only. */
class RecruitmentAgencyComplianceControllerPermissionsTest {

    private static List<Method> endpoints() {
        List<Method> out = new ArrayList<>();
        for (Method m : RecruitmentAgencyComplianceController.class.getDeclaredMethods()) {
            if (m.isAnnotationPresent(GetMapping.class) || m.isAnnotationPresent(PostMapping.class) || m.isAnnotationPresent(PutMapping.class)) out.add(m);
        }
        return out;
    }

    private static String rule(String name) {
        return endpoints().stream().filter(m -> m.getName().equals(name)).findFirst()
                .orElseThrow(() -> new AssertionError("No endpoint " + name)).getAnnotation(PreAuthorize.class).value();
    }

    @Test
    void everyEndpointIsGuardedByARecruitmentPermission() {
        assertThat(endpoints()).hasSize(10);
        for (Method m : endpoints()) {
            PreAuthorize p = m.getAnnotation(PreAuthorize.class);
            assertThat(p).as(m.getName()).isNotNull();
            assertThat(p.value()).as(m.getName()).contains("RECRUITMENTAGENCY_").doesNotContain("USER_");
        }
    }

    @Test
    void changingAgreementsConsentAndSettingsNeedsManageOrAdmin() {
        for (String name : List.of("createAgreement", "updateAgreement", "activateAgreement", "terminateAgreement",
                "recordConsent", "withdrawConsent", "updateSubmissionRules")) {
            assertThat(rule(name)).as(name).contains("RECRUITMENTAGENCY_MANAGE").doesNotContain("RECRUITMENTAGENCY_READ'");
        }
    }

    @Test
    void candidateConsentsAreReadWithTheCandidateReadPermission() {
        assertThat(rule("listConsents")).contains("RECRUITMENTAGENCY_CANDIDATE_READ");
    }
}
