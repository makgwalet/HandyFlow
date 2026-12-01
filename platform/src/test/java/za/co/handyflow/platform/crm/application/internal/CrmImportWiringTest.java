package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the import screen's two calls exist and the file is really processed in the background. */
class CrmImportWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/" + p)); }

    @Test
    void thePostAndPollEndpointsTheScreenCallsExist() throws Exception {
        String s = read("api/CustomerImportController.java");
        assertThat(s).contains("@RequestMapping(\"/api/v1/crm/customers/import\")").contains("@PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)")
                .contains("@GetMapping(\"/{jobId}\")").contains("HttpStatus.ACCEPTED").contains("hasAuthority('CUSTOMER_CREATE')");
    }

    @Test
    void theServiceStartsTheBackgroundWorkThroughItsOwnProxyNotThis() throws Exception {
        String s = read("application/internal/CustomerImportService.java");
        assertThat(s).contains("self.processAsync(tenantId, bytes, job.getId(), initiatedBy)").doesNotContain("        processAsync(tenantId, file");
        assertThat(s).contains("@org.springframework.context.annotation.Lazy").contains("private CustomerImportService self;");
    }

    @Test
    void theJobIsCommittedBeforeTheBackgroundThreadLooksForIt() throws Exception {
        String s = read("application/internal/CustomerImportService.java");
        int start = s.indexOf("public UUID startImport");
        String before = s.substring(Math.max(0, start - 80), start);
        assertThat(before).doesNotContain("@Transactional");
    }

    @Test
    void theBackgroundThreadGetsAndReleasesTheTenant() throws Exception {
        String s = read("application/internal/CustomerImportService.java");
        assertThat(s).contains("TenantContext.setTenantId(tenantId.getValue().toString())").contains("} finally {\n            if (previous == null) TenantContext.clear()");
    }

    @Test
    void theUploadIsReadBeforeTheRequestEndsAndNotPassedAlong() throws Exception {
        String s = read("application/internal/CustomerImportService.java");
        assertThat(s).contains("bytes = file.getBytes()").contains("public void processAsync(TenantId tenantId, byte[] content,");
        assertThat(s.indexOf("MultipartFile file, UUID jobId")).isEqualTo(-1);
    }

    @Test
    void rowsAreReadByTheSharedParserAndCheckedLikeTheForm() throws Exception {
        String s = read("application/internal/CustomerImportService.java");
        assertThat(s).contains("CsvParser.parse(new String(content, StandardCharsets.UTF_8))").contains("ImportRowRules.problem(")
                .doesNotContain("readLine()").doesNotContain("static String[] parseCsvRow");
    }
}
