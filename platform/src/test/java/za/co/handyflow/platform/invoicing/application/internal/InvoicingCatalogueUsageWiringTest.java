package za.co.handyflow.platform.invoicing.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check deleting a catalogue item asks invoicing first (the services need Spring and Postgres). */
class InvoicingCatalogueUsageWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/" + p)); }

    @Test
    void theCatalogueAsksEveryModuleBeforeDeleting() throws Exception {
        String s = read("catalogue/application/internal/CatalogueService.java");
        assertThat(s).contains("List<za.co.handyflow.platform.catalogue.CatalogueUsage> otherUsages").contains("u.openUses(tenantId, id)");
        assertThat(s.indexOf("deleteBlocker(tenantId, item, variants)")).isLessThan(s.indexOf("item.softDelete(caller.userId())"));
    }

    @Test
    void invoicingReportsOpenQuotesAndRunningSchedulesOnly() throws Exception {
        assertThat(read("invoicing/application/internal/InvoicingCatalogueUsage.java")).contains("implements CatalogueUsage").contains("open quote ").contains("recurring schedule '");
        String q = read("invoicing/domain/repository/QuoteItemUseRepository.java");
        assertThat(q).contains("q.deletedAt IS NULL").contains("QuoteStatus.DRAFT").contains("QuoteStatus.SENT").doesNotContain("ACCEPTED");
        String r = read("invoicing/domain/repository/ScheduleItemUseRepository.java");
        assertThat(r).contains("RecurringScheduleStatus.ACTIVE").contains("RecurringScheduleStatus.PAUSED").doesNotContain("CANCELLED");
    }
}
