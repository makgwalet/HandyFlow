package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.domain.model.CustomerStatus;
import za.co.handyflow.platform.crm.domain.model.CustomerType;

class SegmentCsvRulesTest {
    private static final LocalDate DAY = LocalDate.of(2026, 11, 30);

    @Test void headerAndLine() {
        assertThat(SegmentCsvRules.header()).isEqualTo("Name,Email,Phone,Type,Status\r\n");
        assertThat(SegmentCsvRules.line(new SegmentCsvRules.Row("Tau Mining", "a@tau.co.za", "+27112345678", CustomerType.CUSTOMER, CustomerStatus.ACTIVE)))
                .isEqualTo("Tau Mining,a@tau.co.za,'+27112345678,Customer,Active\r\n");
    }

    @Test void missingValuesAreEmpty() {
        assertThat(SegmentCsvRules.line(new SegmentCsvRules.Row("X", null, null, null, null))).isEqualTo("X,,,,\r\n");
    }

    @Test void aNameThatLooksLikeAFormulaIsDefused() {
        assertThat(SegmentCsvRules.line(new SegmentCsvRules.Row("=1+1", null, null, CustomerType.LEAD, CustomerStatus.ACTIVE)).startsWith("'=1+1,")).isTrue();
    }

    @Test void fileNameIsASafeSlugOfTheSegment() {
        assertThat(SegmentCsvRules.filename("Gauteng VIPs (2026)", DAY)).isEqualTo("segment-gauteng-vips-2026-2026-11-30.csv");
        assertThat(SegmentCsvRules.filename("  !!  ", DAY)).isEqualTo("segment-export-2026-11-30.csv");
        assertThat(SegmentCsvRules.filename(null, DAY)).isEqualTo("segment-export-2026-11-30.csv");
        assertThat(SegmentCsvRules.filename("a/b\"c\r\nd", DAY)).isEqualTo("segment-a-b-c-d-2026-11-30.csv");
        String longName = SegmentCsvRules.filename("x".repeat(100), DAY);
        assertThat(longName.length() <= "segment-".length() + 40 + "-2026-11-30.csv".length()).isTrue();
    }

    @Test void theEndpointIsGuardedAndTheExportIsAudited() throws Exception {
        String c = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/api/SegmentController.java"));
        int i = c.indexOf("@GetMapping(\"/{id}/export/csv\")");
        assertThat(i > 0 && c.substring(i, i + 120).contains("hasAuthority('CUSTOMER_EXPORT')")).isTrue();
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/SegmentExportService.java"));
        assertThat(s.contains("AuditAction.EXPORTED")).isTrue();
        assertThat(s.contains("segmentService.memberIds(tenantId, id)")).isTrue();
    }
}
