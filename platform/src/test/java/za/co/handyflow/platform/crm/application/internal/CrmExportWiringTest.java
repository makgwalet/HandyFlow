package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the export no longer mixes a stream and a writer, needs its own permission and is audited. */
class CrmExportWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/" + p)); }
    private static final String CRM = "java/za/co/handyflow/platform/crm/";

    @Test
    void theControllerNeverTouchesTheOutputStream() throws Exception {
        String s = read(CRM + "api/CustomerExportController.java");
        String code = s.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//.*", "");
        assertThat(code).doesNotContain("getOutputStream()");
        assertThat(code).contains("response.getWriter()");
    }

    @Test
    void theServiceWritesTheByteOrderMarkBeforeTheRows() throws Exception {
        String s = read(CRM + "application/internal/CustomerExportService.java");
        assertThat(s.split("writer.write\\(CsvRules.BOM\\)", -1).length - 1).isEqualTo(2);
        assertThat(s.indexOf("writer.write(CsvRules.BOM)")).isLessThan(s.indexOf("writeCsv(customers, writer)"));
    }

    @Test
    void theCsvExportNeedsTheExportPermissionNotJustRead() throws Exception {
        String s = read(CRM + "api/CustomerExportController.java");
        assertThat(s).contains("@PreAuthorize(\"hasAuthority('CUSTOMER_EXPORT')\")")
                .contains("hasAuthority('CUSTOMER_EXPORT') and hasAuthority('CUSTOMER_DELETE')");
        assertThat(s.replaceAll("(?s)/\\*.*?\\*/", "")).doesNotContain("CUSTOMER_READ");
    }

    @Test
    void everyExportIsAuditedAndTheTransactionCanWrite() throws Exception {
        String s = read(CRM + "application/internal/CustomerExportService.java");
        assertThat(s.split("AuditAction.EXPORTED", -1).length - 1).isEqualTo(2);
        assertThat(s).doesNotContain("@Transactional(readOnly = true)");
    }

    @Test
    void theServiceUsesTheSharedCsvRules() throws Exception {
        String s = read(CRM + "application/internal/CustomerExportService.java");
        assertThat(s).contains("CsvRules.row(fields)").doesNotContain("private static String csvField");
    }

    @Test
    void thePermissionIsRegisteredWithItsMetadataAndGrantedToTheExistingManagers() throws Exception {
        String s = read("resources/db/migration/V1017__crm_customer_export_permission.sql");
        assertThat(s).contains("(gen_random_uuid(), 'CUSTOMER_EXPORT'").contains("'crm'").contains("'SENSITIVE'")
                .contains("'SETTINGS_MANAGE', 'CUSTOMER_DELETE'").contains("r.name = 'ADMIN'");
    }
}
