package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/** Who may do what with refunds, signed agreement copies, erasure requests and candidate CV uploads. */
class RecruitmentAgencyPhase4ControllerPermissionsTest {

    private static PreAuthorize on(Class<?> c, String method) {
        for (Method m : c.getDeclaredMethods()) if (m.getName().equals(method)) return m.getAnnotation(PreAuthorize.class);
        throw new AssertionError("No method " + method);
    }

    @Test
    void refundsNeedTheBillingPermissionToPayAndReadToList() {
        assertThat(on(RecruitmentAgencyRefundController.class, "record").value()).contains("RECRUITMENTAGENCY_BILLING_MANAGE");
        assertThat(on(RecruitmentAgencyRefundController.class, "list").value()).contains("RECRUITMENTAGENCY_READ").doesNotContain("BILLING_MANAGE");
    }

    @Test
    void uploadingASignedCopyNeedsManageButOpeningNeedsOnlyRead() {
        assertThat(on(RecruitmentAgencyAgreementFileController.class, "upload").value()).contains("RECRUITMENTAGENCY_MANAGE");
        assertThat(on(RecruitmentAgencyAgreementFileController.class, "download").value()).contains("RECRUITMENTAGENCY_READ");
    }

    @Test
    void candidateSelfServiceIsPortalOnlyAndAgencyDecisionsNeedManage() {
        for (String m : new String[]{"uploadMyCv", "askErasure", "myErasure"}) {
            assertThat(on(RecruitmentAgencyCandidateDataController.class, m).value()).isEqualTo("hasAuthority('PORTAL_USER')");
        }
        for (String m : new String[]{"complete", "refuse"}) {
            assertThat(on(RecruitmentAgencyCandidateDataController.class, m).value()).contains("RECRUITMENTAGENCY_MANAGE").doesNotContain("PORTAL_USER");
        }
        assertThat(on(RecruitmentAgencyCandidateDataController.class, "list").value()).contains("RECRUITMENTAGENCY_READ").doesNotContain("PORTAL_USER");
    }

    @Test
    void openingAReplacementSearchNeedsThePlacementPermission() {
        assertThat(on(RecruitmentAgencyController.class, "openReplacementSearch").value()).contains("RECRUITMENTAGENCY_PLACEMENT_MANAGE");
    }

    @Test
    void everyEndpointInTheNewControllersIsGuarded() {
        for (Class<?> c : new Class<?>[]{RecruitmentAgencyRefundController.class, RecruitmentAgencyAgreementFileController.class, RecruitmentAgencyCandidateDataController.class}) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.isAnnotationPresent(GetMapping.class) || m.isAnnotationPresent(PostMapping.class)) {
                    assertThat(m.getAnnotation(PreAuthorize.class)).as(c.getSimpleName() + "." + m.getName()).isNotNull();
                }
            }
        }
    }
}
