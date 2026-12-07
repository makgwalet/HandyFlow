package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CatalogueNotificationRulesTest {
    @Test
    void aPriceWaitingAlertNamesTheItemAndTheChange() {
        var t = CatalogueNotificationRules.priceWaiting("Cement 50kg", "Retail: R 100.00 -> R 120.00 from 1 Dec");
        assertThat(t.title()).contains("Cement 50kg");
        assertThat(t.message()).contains("waiting for your decision");
        assertThat(t.message()).contains("R 120.00");
    }

    @Test
    void aDecisionAlertSaysApprovedOrRejectedAndKeepsTheNote() {
        var yes = CatalogueNotificationRules.priceDecided(true, "Cement", "Retail: 100 -> 120", null);
        assertThat(yes.title()).contains("approved");
        assertThat(yes.message()).doesNotContain("Note:");
        var no = CatalogueNotificationRules.priceDecided(false, "Cement", "Retail: 100 -> 120", " Too high ");
        assertThat(no.title()).contains("rejected");
        assertThat(no.message()).contains("Note: Too high");
    }

    @Test
    void itemAlertsDoNotRepeatAnyPrice() {
        var w = CatalogueNotificationRules.itemWaiting("Paint 5L", "Please check the VAT class");
        assertThat(w.message()).contains("submitted for approval");
        assertThat(w.message()).contains("Please check the VAT class");
        assertThat(CatalogueNotificationRules.itemDecided(true, "Paint 5L", null).message()).contains("now active");
        assertThat(CatalogueNotificationRules.itemDecided(false, "Paint 5L", "Wrong unit").message()).contains("rejected");
    }

    @Test
    void aMissingItemNameStillReadsWell() {
        assertThat(CatalogueNotificationRules.itemWaiting(null, null).title()).contains("An item");
        assertThat(CatalogueNotificationRules.priceWaiting(" ", null).message()).contains("An item");
    }

    @Test
    void theActorAndRepeatsAndBlanksAreLeftOut() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), me = UUID.randomUUID();
        List<UUID> out = CatalogueNotificationRules.without(Arrays.asList(a, me, b, a, null), me);
        assertThat(out).containsExactly(a, b);
        assertThat(CatalogueNotificationRules.without(Arrays.asList(me), me)).isEmpty();
        assertThat(CatalogueNotificationRules.without(Arrays.asList(a), null)).containsExactly(a);
    }
}
