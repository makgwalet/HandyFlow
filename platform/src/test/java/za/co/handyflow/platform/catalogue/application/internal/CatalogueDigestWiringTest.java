package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the digest and import alerts are wired in and optional (the services need Spring). */
class CatalogueDigestWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/" + p)); }
    private static final String CAT = "catalogue/application/internal/";

    @Test
    void theNightlyJobSendsOneDigestPerTenantAfterTheLoop() throws Exception {
        String s = read(CAT + "CataloguePriceScheduler.java");
        assertThat(s).contains("Map<TenantId, List<String>> digest").contains("digest.forEach(notifier::pricesApplied)");
        assertThat(s.indexOf("digest.forEach")).isGreaterThan(s.indexOf("pricing.dueChangeIds()"));
        assertThat(s).contains("@Autowired(required = false)");
    }

    @Test
    void appliedChangesReportWhatTheyDid() throws Exception {
        String s = read(CAT + "CataloguePricingService.java");
        assertThat(s).contains("public record Applied(TenantId tenantId, String line)").contains("public Applied applyOneLine(UUID changeId)");
        assertThat(s).contains("public boolean applyOne(UUID changeId) { return applyOneLine(changeId) != null; }");
    }

    @Test
    void anImportTellsTheImporterOnlyAfterTheJobIsSaved() throws Exception {
        String s = read(CAT + "CatalogueImportService.java");
        assertThat(s).contains("importNotifier.importFinished(tenantId, caller.userId(), r.fileName(), created, updated, skipped, failed)");
        assertThat(s.indexOf("importNotifier.importFinished")).isGreaterThan(s.indexOf("jobRepository.save(CatalogueImportJob.of"));
        String n = read(CAT + "CatalogueNotifier.java");
        assertThat(n).contains("CatalogueNotificationRules.importNeedsAlert(skipped, failed)").contains("PRICE_WRITE");
    }

    @Test
    void theNewNotificationTypesExist() throws Exception {
        String t = read("notifications/domain/model/NotificationType.java");
        assertThat(t).contains("CATALOGUE_PRICES_APPLIED(").contains("CATALOGUE_IMPORT_DONE(");
    }
}
