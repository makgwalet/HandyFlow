package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class RestoreRulesTest {
    @Test
    void anItemWhoseNameSkuAndBarcodeAreFreeCanComeBack() {
        assertThat(RestoreRules.problem("Cement", "C1", "600", false, false, false, false, false)).isNull();
    }

    @Test
    void aTakenNameSkuOrBarcodeBlocksIt() {
        assertThat(RestoreRules.problem("Cement", "C1", "600", true, false, false, false, false)).contains("'Cement'");
        assertThat(RestoreRules.problem("Cement", "C1", "600", false, true, false, false, false)).contains("SKU 'C1'");
        assertThat(RestoreRules.problem("Cement", "C1", "600", false, false, true, false, false)).contains("barcode '600'");
        assertThat(RestoreRules.problem("Cement", null, null, false, true, true, false, false)).isNull();
    }

    @Test
    void aVariantNeedsItsMainItemFirst() {
        assertThat(RestoreRules.problem("Cement 50", "C1", null, false, false, false, true, false)).contains("Restore the main item");
        assertThat(RestoreRules.problem("Cement 50", "C1", null, false, false, false, true, true)).isNull();
    }

    @Test
    void variantsDeletedWithTheirParentAreTheOnesThatComeBack() {
        Instant t = Instant.parse("2026-11-30T10:00:00Z");
        assertThat(RestoreRules.deletedTogether(t, t.plusSeconds(2))).isTrue();
        assertThat(RestoreRules.deletedTogether(t, t.plusSeconds(3600))).isFalse();
        assertThat(RestoreRules.deletedTogether(t, null)).isFalse();
    }
}
