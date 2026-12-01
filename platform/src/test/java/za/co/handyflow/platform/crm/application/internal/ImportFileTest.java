package za.co.handyflow.platform.crm.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ImportFileTest {

    @Test void aZipHeaderIsAnXlsxAndCsvTextIsNot() {
        assertThat(ImportFile.isXlsx(new byte[]{0x50, 0x4B, 0x03, 0x04, 0x14, 0x00})).isTrue();
        assertThat(ImportFile.isXlsx("name,email\nA,a@b.co".getBytes())).isFalse();
        assertThat(ImportFile.isXlsx(new byte[]{0x50, 0x4B})).isFalse();
        assertThat(ImportFile.isXlsx(new byte[0])).isFalse();
        assertThat(ImportFile.isXlsx(null)).isFalse();
    }

    @Test void aCsvThatStartsWithPKIsStillCsv() {
        assertThat(ImportFile.isXlsx("PK Plumbing,pk@x.co".getBytes())).isFalse();
    }

    @Test void onlyCsvAndXlsxNamesAreAllowed() {
        assertThat(ImportFile.allowedName("a.csv")).isTrue();
        assertThat(ImportFile.allowedName("A.XLSX")).isTrue();
        assertThat(ImportFile.allowedName("a.xls")).isFalse();
        assertThat(ImportFile.allowedName("a.txt")).isFalse();
        assertThat(ImportFile.allowedName(null)).isFalse();
    }

    @Test void theServiceAndControllerUseThem() throws Exception {
        String service = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/CustomerImportService.java"));
        assertThat(service.contains("ImportFile.isXlsx(content)")).isTrue();
        assertThat(service.contains("XlsxRows.read(content, MAX_ROWS + 2)")).isTrue();
        String controller = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/api/CustomerImportController.java"));
        assertThat(controller.contains("ImportFile.allowedName(name)")).isTrue();
    }
}
