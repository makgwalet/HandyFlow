package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Random;
import org.junit.jupiter.api.Test;

class BarcodeRulesTest {
    @Test
    void acceptsAValidProductBarcodeAndAnyPrintableCode() {
        assertThat(BarcodeRules.clean(" 5901234123457 ")).isEqualTo("5901234123457");
        assertThat(BarcodeRules.clean("96385074")).isEqualTo("96385074");
        assertThat(BarcodeRules.clean("CASE-12/A")).isEqualTo("CASE-12/A");
        assertThat(BarcodeRules.clean("12345")).isEqualTo("12345");   // not a product-number length: kept as typed
    }

    @Test
    void refusesAWrongCheckDigitOnAProductNumber() {
        assertThatThrownBy(() -> BarcodeRules.clean("5901234123458")).hasMessageContaining("check digit");
        assertThatThrownBy(() -> BarcodeRules.clean("96385075")).hasMessageContaining("8-digit");
    }

    @Test
    void refusesEmptyShortLongOrSpacedCodes() {
        assertThatThrownBy(() -> BarcodeRules.clean(" ")).hasMessageContaining("at least 3");
        assertThatThrownBy(() -> BarcodeRules.clean("ab")).hasMessageContaining("at least 3");
        assertThatThrownBy(() -> BarcodeRules.clean("a".repeat(41))).hasMessageContaining("at most 40");
        assertThatThrownBy(() -> BarcodeRules.clean("AB CD")).hasMessageContaining("without spaces");
    }

    @Test
    void theNoteIsOptionalAndLimited() {
        assertThat(BarcodeRules.note("  ")).isNull();
        assertThat(BarcodeRules.note(" Case of 12 ")).isEqualTo("Case of 12");
        assertThatThrownBy(() -> BarcodeRules.note("x".repeat(61))).hasMessageContaining("at most 60");
    }

    @Test
    void generatedCodesAreValidInStoreEan13s() {
        var rnd = new Random(7);
        for (int i = 0; i < 200; i++) {
            String code = BarcodeRules.generate(rnd);
            assertThat(code.length()).isEqualTo(13);
            assertThat(code.startsWith("2")).isTrue();
            assertThat(LabelRules.validGs1(code)).isTrue();
            assertThat(LabelRules.kind(code)).isEqualTo(LabelRules.Kind.EAN_13);
        }
    }

    @Test
    void checkDigitMatchesAKnownCode() {
        assertThat(BarcodeRules.checkDigit("590123412345")).isEqualTo('7');
    }
}
