package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/** Anyone in recruitment can see credit notes; only billing managers can issue them. */
class RecruitmentAgencyCreditNoteControllerPermissionsTest {

    @Test
    void issuingNeedsTheBillingPermissionAndListingNeedsOnlyRead() {
        int seen = 0;
        for (Method m : RecruitmentAgencyCreditNoteController.class.getDeclaredMethods()) {
            PreAuthorize p = m.getAnnotation(PreAuthorize.class);
            if (m.isAnnotationPresent(PostMapping.class)) {
                assertThat(p.value()).contains("RECRUITMENTAGENCY_BILLING_MANAGE");
                seen++;
            } else if (m.isAnnotationPresent(GetMapping.class)) {
                assertThat(p.value()).contains("RECRUITMENTAGENCY_READ").doesNotContain("BILLING_MANAGE");
                seen++;
            }
        }
        assertThat(seen).isEqualTo(2);
    }
}
