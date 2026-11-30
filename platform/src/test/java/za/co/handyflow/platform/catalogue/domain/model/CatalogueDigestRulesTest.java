package za.co.handyflow.platform.catalogue.domain.model;



import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.AssertionsForClassTypes.assertThat;

class CatalogueDigestRulesTest {
    @Test
    void oneAppliedPriceReadsAsOne() {
        var t = CatalogueNotificationRules.pricesApplied(List.of("Cement 50kg: Retail R100.00 -> R120.00"));
        assertThat(t.title()).isEqualTo("Scheduled price took effect");
        assertThat(t.message()).contains("A scheduled price change took effect:").contains("- Cement 50kg");
    }

    @Test
    void manyAreListedUpToALimitThenCounted() {
        List<String> lines = new ArrayList<>();
        for (int i = 1; i <= 13; i++) lines.add("Item " + i);
        var t = CatalogueNotificationRules.pricesApplied(lines);
        assertThat(t.title()).isEqualTo("13 scheduled prices took effect");
        assertThat(t.message()).contains("- Item 10").doesNotContain("- Item 11").contains("...and 3 more.");
    }

    @Test
    void anImportOnlyAlertsWhenSomethingWentWrong() {
        assertThat(CatalogueNotificationRules.importNeedsAlert(0, 0)).isFalse();
        assertThat(CatalogueNotificationRules.importNeedsAlert(2, 0)).isTrue();
        assertThat(CatalogueNotificationRules.importNeedsAlert(0, 1)).isTrue();
    }

    @Test
    void theImportAlertSaysWhatHappenedToTheRows() {
        var t = CatalogueNotificationRules.importFinished(" items.csv ", 10, 4, 2, 1);
        assertThat(t.title()).isEqualTo("Catalogue import finished with problems");
        assertThat(t.message()).contains("Your import of items.csv finished: 10 added, 4 updated, 2 left out, 1 failed.");
        assertThat(CatalogueNotificationRules.importFinished(null, 0, 0, 1, 0).message()).startsWith("Your import finished");
    }
}
