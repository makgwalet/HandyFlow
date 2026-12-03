package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

class RecruitmentAgencyTempControllerPermissionsTest {

    private String permissions(String method) {
        for (Method m : RecruitmentAgencyTempController.class.getDeclaredMethods()) {
            if (m.getName().equals(method)) return m.getAnnotation(PreAuthorize.class).value();
        }
        throw new AssertionError("No endpoint " + method);
    }

    @Test
    void everyEndpointIsProtected() {
        for (Method m : RecruitmentAgencyTempController.class.getDeclaredMethods()) {
            if (m.getDeclaringClass() != RecruitmentAgencyTempController.class || m.isSynthetic()) continue;
            if (java.lang.reflect.Modifier.isPublic(m.getModifiers())) assertThat(m.getAnnotation(PreAuthorize.class)).as(m.getName()).isNotNull();
        }
    }

    @Test
    void readingNeedsReadRights() {
        for (String m : new String[] { "list", "timesheets", "pending", "billable", "tempInvoices", "schedule" }) {
            assertThat(permissions(m)).as(m).contains("RECRUITMENTAGENCY_READ").doesNotContain("PLACEMENT_MANAGE").doesNotContain("BILLING_MANAGE");
        }
    }

    @Test
    void assignmentsAndCapturingNeedPlacementManage() {
        for (String m : new String[] { "create", "update", "end", "saveHours", "submit" }) {
            assertThat(permissions(m)).as(m).contains("RECRUITMENTAGENCY_PLACEMENT_MANAGE").contains("RECRUITMENTAGENCY_ADMIN").doesNotContain("RECRUITMENTAGENCY_READ");
        }
    }

    @Test
    void approvingNeedsBillingRightsNotJustCapturingRights() {
        for (String m : new String[] { "approve", "reject", "invoice", "payrollExport" }) {
            assertThat(permissions(m)).as(m).contains("RECRUITMENTAGENCY_BILLING_MANAGE").contains("RECRUITMENTAGENCY_ADMIN").doesNotContain("PLACEMENT_MANAGE");
        }
    }
}
