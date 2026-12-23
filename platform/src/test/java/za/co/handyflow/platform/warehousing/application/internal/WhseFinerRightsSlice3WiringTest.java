package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Finer warehouse rights, slice 3 (V1481). Reads the source: each new right is accepted next to the old ones on exactly the
 * endpoints it was meant for, the old rights still work there, and the approval endpoints did not change.
 */
class WhseFinerRightsSlice3WiringTest {

    private static final String API = "src/main/java/za/co/handyflow/platform/warehousing/api/";
    private static final String MIGRATION = "src/main/resources/db/migration/V1481__warehousing_finer_rights_slice3.sql";

    private static String read(String path) throws IOException { return Files.readString(Path.of(path)); }

    /** The @PreAuthorize text that belongs to the endpoint whose mapping line is exactly {@code mapping} (the nearest one). */
    private static String auth(String file, String mapping) throws IOException {
        String[] lines = read(API + file).split("\n");
        int at = -1;
        for (int i = 0; i < lines.length; i++) if (lines[i].strip().equals(mapping)) { assertThat(at).as("duplicate " + mapping).isEqualTo(-1); at = i; }
        assertThat(at > -1).as(mapping + " in " + file).isTrue();
        for (int d = 0; d < 5; d++) {
            for (int i : new int[]{at + d, at - d}) {
                if (i >= 0 && i < lines.length && lines[i].contains("@PreAuthorize(")) return resolve(file, lines[i]);
            }
        }
        throw new AssertionError("no @PreAuthorize near " + mapping);
    }

    /** When the annotation names a constant (for example {@code @PreAuthorize(APPROVE)}) returns the constant's text instead. */
    private static String resolve(String file, String annotationLine) throws IOException {
        String inner = annotationLine.strip().replaceFirst("^@PreAuthorize\\(", "");
        inner = inner.substring(0, inner.lastIndexOf(')'));
        if (inner.matches("[A-Z_]+")) return constant(file, inner);
        return annotationLine;
    }

    private static String constant(String file, String name) throws IOException {
        for (String l : read(API + file).split("\n")) if (l.contains("String " + name + " =")) return l;
        throw new AssertionError(name);
    }

    private static void accepts(String text, String... rights) {
        for (String r : rights) assertThat(text.contains("'WAREHOUSING_" + r + "'")).as(r + " in " + text).isTrue();
    }

    private static void refuses(String text, String... rights) {
        for (String r : rights) assertThat(text.contains("'WAREHOUSING_" + r + "'")).as(r + " not in " + text).isFalse();
    }

    @Test
    void adjustIsAcceptedToAdjustChangeStatusRaiseAndCancelARequestAndStillManageAndAdmin() throws IOException {
        accepts(auth("WhseInventoryController.java", "@PostMapping(\"/inventory/{id}/adjust\")"), "ADJUST", "MANAGE", "ADMIN");
        accepts(auth("WhseInventoryController.java", "@PostMapping(\"/clients/{clientId}/inventory/status-change\")"), "ADJUST", "MANAGE", "ADMIN");
        accepts(auth("WhseAdjustmentApprovalController.java", "@PostMapping(\"/inventory/{id}/adjustment-requests\")"), "ADJUST", "MANAGE", "ADMIN");
        accepts(auth("WhseAdjustmentApprovalController.java", "@PostMapping(\"/adjustment-requests/{id}/cancel\")"), "ADJUST", "MANAGE", "ADMIN");
    }

    @Test
    void adjustCannotApproveRejectOrChangeTheThreshold() throws IOException {
        String approve = auth("WhseAdjustmentApprovalController.java", "@PostMapping(\"/adjustment-requests/{id}/approve\")");
        String reject = auth("WhseAdjustmentApprovalController.java", "@PostMapping(\"/adjustment-requests/{id}/reject\")");
        assertThat(approve.contains("ADJUST_APPROVE")).isTrue();
        assertThat(reject.contains("ADJUST_APPROVE")).isTrue();
        assertThat(approve.replace("ADJUST_APPROVE", "").contains("'WAREHOUSING_ADJUST'")).isFalse();
        assertThat(reject.replace("ADJUST_APPROVE", "").contains("'WAREHOUSING_ADJUST'")).isFalse();
        refuses(auth("WhseAdjustmentApprovalController.java", "@PutMapping(\"/adjustment-approval-threshold\")"), "ADJUST", "MANAGE");
        refuses(auth("WhseAdjustmentApprovalController.java", "@GetMapping(\"/adjustment-requests/pending\")"), "ADJUST");
    }

    @Test
    void integrationsOpensEveryWebhookEndpointNextToAdmin() throws IOException {
        String c = read(API + "WhseWebhookController.java");
        accepts(constant("WhseWebhookController.java", "ADMIN"), "INTEGRATIONS", "ADMIN");
        int endpoints = 0, at = 0;
        while ((at = c.indexOf("@PreAuthorize(ADMIN)", at)) > -1) { endpoints++; at++; }
        assertThat(endpoints).isEqualTo(10);
        assertThat(c.contains("@PreAuthorize(\"")).isFalse();
        for (String other : new String[]{"MANAGE", "READ"}) refuses(constant("WhseWebhookController.java", "ADMIN"), other);
    }

    @Test
    void reportsOpensEveryOperationsReportNextToTheOldReadRights() throws IOException {
        String c = read(API + "WhseOperationsController.java");
        int reports = 0, at = 0;
        String rule = "hasAnyAuthority('WAREHOUSING_READ','WAREHOUSING_REPORTS','WAREHOUSING_MANAGE','WAREHOUSING_ADMIN')";
        while ((at = c.indexOf(rule, at)) > -1) { reports++; at++; }
        assertThat(reports).isEqualTo(6);
        assertThat(c.split("@GetMapping").length - 1).isEqualTo(6);
    }

    @Test
    void reportsDoesNotOpenAnythingThatChangesData() throws IOException {
        for (String f : new String[]{"WhseInventoryController.java", "WhseBillingController.java", "WhseOutboundOrderController.java",
                "WhseReceivingController.java", "WhseWebhookController.java", "WhseAdjustmentApprovalController.java"})
            assertThat(read(API + f).contains("WAREHOUSING_REPORTS")).as(f).isFalse();
    }

    @Test
    void migrationCreatesTheThreeRightsAndGrantsThemOnlyToTheRolesThatDoTheWorkToday() throws IOException {
        String m = read(MIGRATION);
        for (String r : new String[]{"ADJUST", "INTEGRATIONS", "REPORTS"}) assertThat(m.contains("'WAREHOUSING_" + r + "'")).isTrue();
        assertThat(m.contains("op.name IN ('WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')")).isTrue();
        assertThat(m.contains("WHERE np.name = 'WAREHOUSING_ADJUST'")).isTrue();
        assertThat(m.contains("op.name = 'WAREHOUSING_ADMIN'")).isTrue();
        assertThat(m.contains("WHERE np.name = 'WAREHOUSING_INTEGRATIONS'")).isTrue();
        assertThat(m.contains("op.name IN ('WAREHOUSING_READ', 'WAREHOUSING_MANAGE', 'WAREHOUSING_ADMIN')")).isTrue();
        assertThat(m.contains("WHERE np.name = 'WAREHOUSING_REPORTS'")).isTrue();
        assertThat(m.contains("ON CONFLICT (name) DO NOTHING")).isTrue();
    }
}
