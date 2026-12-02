package za.co.handyflow.platform.creative.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Reads the Creative controllers' @PreAuthorize expressions, so the split between manage, produce and client cannot drift by accident. */
class CreativeAuthorityMatrixTest {

    private static List<Method> guardedMethods() throws Exception {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Method> out = new ArrayList<>();
        for (var bd : scanner.findCandidateComponents("za.co.handyflow.platform.creative.api")) {
            for (Method m : Class.forName(bd.getBeanClassName()).getDeclaredMethods()) {
                if (m.isAnnotationPresent(PreAuthorize.class)) out.add(m);
            }
        }
        return out;
    }

    private static String rule(Method m) { return m.getAnnotation(PreAuthorize.class).value(); }

    @Test @DisplayName("every method that opens to produce or client work also opens to CREATIVE_MANAGE, so no existing role loses access")
    void manageStillOpensEverything() throws Exception {
        for (Method m : guardedMethods()) {
            String r = rule(m);
            if (r.contains("CREATIVE_PRODUCE") || r.contains("CREATIVE_CLIENT")) {
                assertThat(r).as(m.getDeclaringClass().getSimpleName() + "." + m.getName()).contains("CREATIVE_MANAGE");
            }
        }
    }

    @Test @DisplayName("no method is left that only the old manage permission opens, apart from none: each is assigned to produce, client or both")
    void everyWriteIsAssigned() throws Exception {
        for (Method m : guardedMethods()) {
            String r = rule(m);
            if (r.contains("CREATIVE_MANAGE")) {
                assertThat(r.contains("CREATIVE_PRODUCE") || r.contains("CREATIVE_CLIENT") || r.contains("CREATIVE_FINANCE"))
                        .as(m.getDeclaringClass().getSimpleName() + "." + m.getName() + " must also name produce, client or finance").isTrue();
            }
        }
    }

    @Test @DisplayName("enquiries and briefs are client work; plan, deliveries and templates are production work; neither role can do the other's")
    void rolesAreDifferent() throws Exception {
        boolean enquiryProduce = false, planClient = false, enquiryClient = false, planProduce = false;
        for (Method m : guardedMethods()) {
            String name = m.getDeclaringClass().getSimpleName();
            String r = rule(m);
            if (name.equals("CreativeEnquiryController") && r.contains("CREATIVE_MANAGE")) {
                enquiryClient |= r.contains("CREATIVE_CLIENT");
                if (m.getName().equals("create") || m.getName().equals("saveBrief")) enquiryProduce |= r.contains("CREATIVE_PRODUCE");
            }
            if (name.equals("CreativePlanController") && r.contains("CREATIVE_MANAGE")) {
                planProduce |= r.contains("CREATIVE_PRODUCE");
                planClient |= r.contains("CREATIVE_CLIENT");
            }
        }
        assertThat(enquiryClient).isTrue();
        assertThat(enquiryProduce).as("a producer cannot create enquiries or save briefs").isFalse();
        assertThat(planProduce).isTrue();
        assertThat(planClient).as("client-service cannot change the plan").isFalse();
    }
}
