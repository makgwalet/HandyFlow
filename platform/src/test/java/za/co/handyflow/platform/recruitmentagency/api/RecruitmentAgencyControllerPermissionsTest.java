package za.co.handyflow.platform.recruitmentagency.api;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every agency endpoint is guarded by a recruitment permission. Before the hardening patch 13 of them used the generic USER_*
 * permissions, so anyone who could read or update users could list candidates, open CVs or record payments.
 */
class RecruitmentAgencyControllerPermissionsTest {

    private static List<Method> endpoints() {
        List<Method> out = new ArrayList<>();
        for (Method m : RecruitmentAgencyController.class.getDeclaredMethods()) {
            if (m.isAnnotationPresent(GetMapping.class) || m.isAnnotationPresent(PostMapping.class)
                    || m.isAnnotationPresent(PutMapping.class) || m.isAnnotationPresent(DeleteMapping.class)) {
                out.add(m);
            }
        }
        return out;
    }

    private static String rule(String methodName) {
        return endpoints().stream().filter(m -> m.getName().equals(methodName)).findFirst()
                .orElseThrow(() -> new AssertionError("No endpoint " + methodName))
                .getAnnotation(PreAuthorize.class).value();
    }

    @Test
    void thereAreEndpointsToCheck() {
        assertThat(endpoints()).hasSizeGreaterThan(25);
    }

    @Test
    void everyEndpointHasAPermissionCheck() {
        for (Method m : endpoints()) {
            assertThat(m.getAnnotation(PreAuthorize.class)).as(m.getName() + " has @PreAuthorize").isNotNull();
        }
    }

    @Test
    void noEndpointUsesAGenericUserPermission() {
        for (Method m : endpoints()) {
            assertThat(m.getAnnotation(PreAuthorize.class).value()).as(m.getName()).doesNotContain("USER_");
        }
    }

    @Test
    void everyPermissionNamedIsARecruitmentAgencyOne() {
        for (Method m : endpoints()) {
            assertThat(m.getAnnotation(PreAuthorize.class).value()).as(m.getName()).contains("RECRUITMENTAGENCY_");
        }
    }

    @Test
    void cvsNeedTheCvPermissionAndTheTrailNeedsAudit() {
        assertThat(rule("downloadCv")).contains("RECRUITMENTAGENCY_CV");
        assertThat(rule("uploadCv")).contains("RECRUITMENTAGENCY_CV");
        assertThat(rule("searchCandidates")).contains("RECRUITMENTAGENCY_CANDIDATE_READ");
        assertThat(rule("candidateCounts")).contains("RECRUITMENTAGENCY_CANDIDATE_READ");
        assertThat(rule("getCvAccess")).contains("RECRUITMENTAGENCY_AUDIT");
    }

    @Test
    void placementsAndMoneyHaveTheirOwnPermissions() {
        for (String name : new String[]{"submitCandidate", "advanceStage", "markPlaced", "failGuarantee"}) {
            assertThat(rule(name)).as(name).contains("RECRUITMENTAGENCY_PLACEMENT_MANAGE");
        }
        for (String name : new String[]{"generateInvoice", "sendInvoice", "recordPayment"}) {
            assertThat(rule(name)).as(name).contains("RECRUITMENTAGENCY_BILLING_MANAGE");
        }
    }

    @Test
    void readingPlacementsAndInvoicesNeedsOnlyTheReadFamily() {
        for (String name : new String[]{"getPlacements", "getStageHistory", "getInvoices"}) {
            assertThat(rule(name)).as(name).contains("RECRUITMENTAGENCY_READ");
        }
    }
}
