package za.co.handyflow.platform.crm.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

/** Reads the source to check every CRM route is behind the module check and the website capture endpoint is not. */
class CrmModuleGuardWiringTest {
    private static final Path API = Path.of("src/main/java/za/co/handyflow/platform/crm/api");

    @Test
    void oneInterceptorGuardsEveryCrmRoute() throws Exception {
        String s = Files.readString(API.resolve("CrmModuleGuardConfig.java"));
        assertThat(s).contains("guard.requireModule(MODULE_KEY)").contains("MODULE_KEY = \"crm\"").contains(".addPathPatterns(\"/api/v1/crm/**\")")
                .contains("TenantContext.hasTenant()").contains("\"OPTIONS\".equalsIgnoreCase");
    }

    @Test
    void everyCrmControllerSitsUnderTheGuardedPrefixExceptThePublicCapture() throws Exception {
        Pattern p = Pattern.compile("@(?:Request|Get|Post|Put|Patch|Delete)Mapping\\(\"(/api[^\"]*)\"");
        try (var files = Files.list(API)) {
            for (Path f : files.filter(x -> x.toString().endsWith("Controller.java")).toList()) {
                Matcher m = p.matcher(Files.readString(f));
                while (m.find()) {
                    String path = m.group(1);
                    boolean ok = path.startsWith("/api/v1/crm/") || path.equals("/api/v1/public/crm/leads");
                    assertThat(ok).as(f.getFileName() + " maps " + path + " outside the guarded prefix").isTrue();
                }
            }
        }
    }

    @Test
    void thePublicCaptureStaysOutsideTheGuard() throws Exception {
        String s = Files.readString(API.resolve("LeadCaptureController.java"));
        assertThat(s).contains("\"/api/v1/public/crm/leads\"");
        assertThat(Files.readString(API.resolve("CrmModuleGuardConfig.java")).replaceAll("(?s)/\\*.*?\\*/", "")).doesNotContain("/api/v1/public");
    }
}
