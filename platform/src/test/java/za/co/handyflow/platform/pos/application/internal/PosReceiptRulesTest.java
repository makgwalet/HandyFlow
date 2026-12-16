package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class PosReceiptRulesTest {

    private static final String HTML = "<html><body style='x'><div>Shop</div></body></html>";

    @Test void firstPrintIsNotAReprint() {
        assertThat(PosReceiptRules.isReprint(1)).isFalse();
        assertThat(PosReceiptRules.markReprint(HTML, 1)).isEqualTo(HTML);
    }

    @Test void laterPrintsAreNumberedFromOne() {
        assertThat(PosReceiptRules.reprintNumber(2)).isEqualTo(1);
        assertThat(PosReceiptRules.reprintNumber(5)).isEqualTo(4);
        assertThat(PosReceiptRules.reprintNumber(1)).isZero();
    }

    @Test void bannerGoesStraightAfterTheOpeningBodyTag() {
        assertThat(PosReceiptRules.markReprint(HTML, 3)).isEqualTo(
                "<html><body style='x'><div style='text-align:center;font-weight:bold'>*** REPRINT 2 ***</div><div>Shop</div></body></html>");
    }

    @Test void noBodyTagMeansTheBannerGoesFirst() {
        assertThat(PosReceiptRules.markReprint("<div>Shop</div>", 2)).startsWith("<div style='text-align:center;font-weight:bold'>*** REPRINT 1 ***</div><div>Shop");
    }

    @Test void nullHtmlStaysNull() {
        assertThat(PosReceiptRules.markReprint(null, 4)).isNull();
    }
}
