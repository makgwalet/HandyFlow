package za.co.handyflow.platform.crm.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the sensitive CRM actions need their own permission and the migration registers them. */
class CrmPermissionSplitWiringTest {
    private static final Path API = Path.of("src/main/java/za/co/handyflow/platform/crm/api");

    private static String code(String controller) throws Exception {
        return Files.readString(API.resolve(controller + ".java")).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");
    }

    private static int count(String s, String sub) { return s.split(java.util.regex.Pattern.quote(sub), -1).length - 1; }

    @Test
    void rulesAndAutomationNeedCrmAdminToChange() throws Exception {
        assertThat(count(code("WorkflowController"), "CRM_ADMIN")).isEqualTo(3);
        assertThat(count(code("LeadRoutingController"), "CRM_ADMIN")).isEqualTo(5);
        assertThat(count(code("LeadScoringController"), "CRM_ADMIN")).isEqualTo(3);
        assertThat(count(code("CustomFieldController"), "CRM_ADMIN")).isEqualTo(2);
        for (String c : new String[]{"WorkflowController", "LeadRoutingController", "LeadScoringController", "CustomFieldController"})
            assertThat(code(c)).doesNotContain("CUSTOMER_UPDATE");
    }

    @Test
    void webhooksAndKeysNeedCrmIntegrations() throws Exception {
        assertThat(count(code("WebhookController"), "CRM_INTEGRATIONS")).isEqualTo(6);
        assertThat(count(code("LeadCaptureController"), "CRM_INTEGRATIONS")).isEqualTo(3);
        assertThat(code("WebhookController")).doesNotContain("CUSTOMER_UPDATE");
        assertThat(code("LeadCaptureController")).doesNotContain("CUSTOMER_UPDATE");
    }

    @Test
    void theAuditLogTargetsAndMergeHaveTheirOwnPermission() throws Exception {
        assertThat(code("CrmAuditController")).contains("hasAuthority('CRM_AUDIT_READ')").doesNotContain("CUSTOMER_UPDATE");
        assertThat(count(code("CrmTargetController"), "CRM_TARGETS_MANAGE")).isEqualTo(2);
        assertThat(code("CrmTargetController")).contains("CUSTOMER_READ");
        assertThat(code("CustomerMergeController")).contains("hasAuthority('CUSTOMER_MERGE')").contains("hasAuthority('CUSTOMER_READ')");
    }

    @Test
    void theMigrationRegistersAllFivePermissionsWithMetadata() throws Exception {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1018__crm_split_permissions.sql"));
        for (String p : new String[]{"CRM_ADMIN", "CRM_INTEGRATIONS", "CRM_AUDIT_READ", "CRM_TARGETS_MANAGE", "CUSTOMER_MERGE"})
            assertThat(s).contains("(gen_random_uuid(), '" + p + "'");
        assertThat(s).contains("'SETTINGS_MANAGE', 'CUSTOMER_DELETE'").contains("r.name = 'ADMIN'");
    }
}
