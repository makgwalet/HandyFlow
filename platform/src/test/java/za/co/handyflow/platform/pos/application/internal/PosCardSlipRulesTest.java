package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PosCardSlipRulesTest {

    private static final Instant WHEN = Instant.parse("2026-12-17T10:30:00Z");

    @Test void numbersAreSixDigitsAndWidenPastAMillion() {
        assertThat(PosCardSlipRules.number(1)).isEqualTo("GCS-000001");
        assertThat(PosCardSlipRules.number(123456)).isEqualTo("GCS-123456");
        assertThat(PosCardSlipRules.number(1234567)).isEqualTo("GCS-1234567");
        assertThatThrownBy(() -> PosCardSlipRules.number(0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void textTypedByAnyoneCannotAddMarkup() {
        assertThat(PosCardSlipRules.esc("<b>\"Bob's\" & Co</b>")).isEqualTo("&lt;b&gt;&quot;Bob&#39;s&quot; &amp; Co&lt;/b&gt;");
        assertThat(PosCardSlipRules.esc(null)).isEmpty();
        String html = PosCardSlipRules.html("<script>x</script>", null, null, "GCS-000001", WHEN, "<i>Ann</i>", "GC-••••-••••-4T8B",
                new BigDecimal("100"), "EFT", null, null, "<img src=x>", 1);
        assertThat(html).doesNotContain("<script>").doesNotContain("<i>Ann").doesNotContain("<img").contains("&lt;script&gt;");
    }

    @Test void aCashSlipShowsCashAndChangeInSouthAfricanTimeAndOnlyTheMaskedCard() {
        String html = PosCardSlipRules.html("Shop", "1 Main Rd", "011 555", "GCS-000042", WHEN, "Ann", "GC-••••-••••-4T8B",
                new BigDecimal("100"), "CASH", new BigDecimal("120"), new BigDecimal("20"), null, 1);
        assertThat(html).contains("GIFT CARD SALE", "GCS-000042", "17 Dec 2026 12:30", "Cashier: Ann", "GC-••••-••••-4T8B", "R 100.00", "Cash", "R 120.00", "Change", "R 20.00");
        assertThat(html).doesNotContain("REPRINT").doesNotContain("Reference").doesNotContainIgnoringCase("tax invoice").doesNotContain("VAT");
    }

    @Test void aCardOrEftSlipShowsTheReferenceAndNoCashLines() {
        String html = PosCardSlipRules.html("Shop", null, null, "GCS-000043", WHEN, null, "GC-••••-••••-4T8B", new BigDecimal("50"), "CARD", null, null, "AUTH 123", 1);
        assertThat(html).contains("Reference", "AUTH 123", "Card").doesNotContain("Change").doesNotContain("Cashier");
    }

    @Test void theSecondAndLaterPrintsSayReprintNumberedFromOne() {
        assertThat(PosCardSlipRules.html("S", null, null, "GCS-000001", WHEN, null, "m", BigDecimal.TEN, "EFT", null, null, "r", 2)).contains("*** REPRINT 1 ***");
        assertThat(PosCardSlipRules.html("S", null, null, "GCS-000001", WHEN, null, "m", BigDecimal.TEN, "EFT", null, null, "r", 3)).contains("*** REPRINT 2 ***");
    }
}
