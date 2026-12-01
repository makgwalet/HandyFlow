package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.domain.model.LostReason;
import za.co.handyflow.platform.crm.domain.model.OpportunityStage;

class OpportunityCsvRulesTest {

    private static OpportunityCsvRules.Row row(String name, String company, OpportunityStage stage, String lostNote) {
        return new OpportunityCsvRules.Row(name, company, stage, new BigDecimal("12500.5"), new BigDecimal("6250.25"), LocalDate.of(2026, 12, 15),
                "Sipho Dlamini", stage == OpportunityStage.LOST ? LostReason.NOT_A_FIT : null, lostNote,
                Instant.parse("2026-11-01T10:00:00Z"), null);
    }

    @Test void headerNamesEveryColumnAndEndsWithALineBreak() {
        String h = OpportunityCsvRules.header();
        assertThat(h.startsWith("Opportunity,Company,Stage,Amount,Weighted value,Expected close,Owner,")).isTrue();
        assertThat(h.endsWith("Created,Closed\r\n")).isTrue();
    }

    @Test void aLineHasMoneyWithTwoDecimalsDatesAndReadableWords() {
        String line = OpportunityCsvRules.line(row("Pumps", "Tau Mining", OpportunityStage.PROPOSAL, null));
        assertThat(line).isEqualTo("Pumps,Tau Mining,Proposal,12500.50,6250.25,2026-12-15,Sipho Dlamini,,,2026-11-01,\r\n");
    }

    @Test void aLostDealShowsItsReasonAndNote() {
        String line = OpportunityCsvRules.line(row("Boiler", "Cape Wines", OpportunityStage.LOST, "Went with a rival, on price"));
        assertThat(line.contains(",Lost,")).isTrue();
        assertThat(line.contains(",Not a fit,\"Went with a rival, on price\",")).isTrue();
    }

    @Test void aCellThatLooksLikeAFormulaIsDefused() {
        String line = OpportunityCsvRules.line(row("=HYPERLINK(\"http://x\")", "+27 Corp", OpportunityStage.QUALIFIED, null));
        assertThat(line.startsWith("\"'=HYPERLINK(")).isTrue();
        assertThat(line.contains(",'+27 Corp,")).isTrue();
    }

    @Test void missingValuesAreEmptyNotTheWordNull() {
        var r = new OpportunityCsvRules.Row("X", null, OpportunityStage.PROSPECTING, null, null, null, null, null, null, null, null);
        assertThat(OpportunityCsvRules.line(r)).isEqualTo("X,,Prospecting,,,,,,,,\r\n");
    }

    @Test void fileNameSaysWhatIsInside() {
        assertThat(OpportunityCsvRules.filename(false, LocalDate.of(2026, 11, 30))).isEqualTo("opportunities-2026-11-30.csv");
        assertThat(OpportunityCsvRules.filename(true, LocalDate.of(2026, 11, 30))).isEqualTo("opportunities-open-2026-11-30.csv");
    }

    @Test void tooManyRowsIsSaidInPlainWords() {
        assertThat(OpportunityCsvRules.tooMany(60000).contains("60000")).isTrue();
        assertThat(OpportunityCsvRules.tooMany(60000).contains("open ones")).isTrue();
    }

    @Test void theEndpointNeedsTheExportPermissionAndTheExportIsAudited() throws Exception {
        String c = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/api/OpportunityExportController.java"));
        assertThat(c.contains("hasAuthority('CUSTOMER_EXPORT')")).isTrue();
        assertThat(c.contains("requireModule(\"crm\")")).isTrue();
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/OpportunityExportService.java"));
        assertThat(s.contains("AuditAction.EXPORTED")).isTrue();
        assertThat(s.contains("@Transactional\n")).isTrue();
        assertThat(s.contains("@Transactional(readOnly")).isFalse();
    }
}
