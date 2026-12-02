package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencyClientProfileControllerPermissionsTest {

    private static PreAuthorize on(String method) {
        for (Method m : RecruitmentAgencyClientProfileController.class.getDeclaredMethods())
            if (m.getName().equals(method)) return m.getAnnotation(PreAuthorize.class);
        throw new AssertionError("No method " + method);
    }

    @Test
    void readingTheProfileAndHistoryNeedsOnlyRead() {
        for (String m : new String[]{"profile", "interactions", "contacts"}) {
            assertThat(on(m).value()).contains("RECRUITMENTAGENCY_READ");
        }
    }

    @Test
    void changingDetailsContactsAndLoggingContactNeedsManage() {
        for (String m : new String[]{"updateDetails", "addContact", "updateContact", "removeContact", "logInteraction"}) {
            assertThat(on(m).value()).contains("RECRUITMENTAGENCY_MANAGE").doesNotContain("RECRUITMENTAGENCY_READ");
        }
    }

    @Test
    void everyEndpointIsGuarded() {
        for (Method m : RecruitmentAgencyClientProfileController.class.getDeclaredMethods()) {
            if (m.isAnnotationPresent(GetMapping.class) || m.isAnnotationPresent(PostMapping.class)
                    || m.isAnnotationPresent(PutMapping.class) || m.isAnnotationPresent(DeleteMapping.class)) {
                assertThat(m.getAnnotation(PreAuthorize.class)).as(m.getName()).isNotNull();
            }
        }
    }
}
