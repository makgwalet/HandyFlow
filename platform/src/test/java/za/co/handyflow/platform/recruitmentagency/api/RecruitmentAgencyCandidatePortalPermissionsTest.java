package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/** Portal endpoints need a portal login, except sign-up; the agency's invite endpoints need recruitment permissions. */
class RecruitmentAgencyCandidatePortalPermissionsTest {

    @Test
    void everyPortalEndpointExceptSignUpNeedsAPortalLogin() {
        for (Method m : RecruitmentAgencyCandidatePortalController.class.getDeclaredMethods()) {
            if (m.getName().equals("register") || m.isSynthetic() || java.lang.reflect.Modifier.isPrivate(m.getModifiers())) continue;
            PreAuthorize p = m.getAnnotation(PreAuthorize.class);
            assertThat(p).as(m.getName()).isNotNull();
            assertThat(p.value()).as(m.getName()).contains("PORTAL_USER");
        }
    }

    @Test
    void inviteAndRevokeNeedManagePermission() {
        for (Method m : RecruitmentAgencyCandidateAccessController.class.getDeclaredMethods()) {
            PreAuthorize p = m.getAnnotation(PreAuthorize.class);
            assertThat(p).as(m.getName()).isNotNull();
            assertThat(p.value()).contains("RECRUITMENTAGENCY_");
            if (!m.getName().equals("list")) assertThat(p.value()).contains("RECRUITMENTAGENCY_MANAGE");
        }
    }
}
