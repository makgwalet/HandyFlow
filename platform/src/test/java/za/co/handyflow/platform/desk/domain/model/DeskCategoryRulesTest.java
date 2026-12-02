package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeskCategoryRulesTest {

    @Test
    void aGoodCategoryPasses() {
        assertThat(DeskCategoryRules.problem("Billing", "Invoices and payments", "#1A2B3C", 10)).isNull();
        assertThat(DeskCategoryRules.problem("Billing", null, null, 0)).isNull();
        assertThat(DeskCategoryRules.problem("Billing", "", "", 0)).isNull();
    }

    @Test
    void nameIsRequiredAndLimited() {
        assertThat(DeskCategoryRules.problem(null, null, null, 0)).contains("name");
        assertThat(DeskCategoryRules.problem("   ", null, null, 0)).contains("name");
        assertThat(DeskCategoryRules.problem("x".repeat(101), null, null, 0)).contains("100");
    }

    @Test
    void colourMustBeSixDigitHex() {
        assertThat(DeskCategoryRules.problem("A", null, "red", 0)).contains("colour");
        assertThat(DeskCategoryRules.problem("A", null, "#12345", 0)).contains("colour");
        assertThat(DeskCategoryRules.problem("A", null, "#12345G", 0)).contains("colour");
    }

    @Test
    void orderAndDescriptionLimits() {
        assertThat(DeskCategoryRules.problem("A", null, null, -1)).contains("order");
        assertThat(DeskCategoryRules.problem("A", null, null, 10000)).contains("order");
        assertThat(DeskCategoryRules.problem("A", "x".repeat(501), null, 0)).contains("description");
    }

    @Test
    void blankBecomesNull() {
        assertThat(DeskCategoryRules.blankToNull("  ")).isNull();
        assertThat(DeskCategoryRules.blankToNull(" a ")).isEqualTo("a");
        assertThat(DeskCategoryRules.blankToNull(null)).isNull();
    }
}
