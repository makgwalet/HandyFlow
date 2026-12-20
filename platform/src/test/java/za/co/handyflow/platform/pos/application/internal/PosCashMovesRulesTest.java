package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PosCashMovesRulesTest {
    private static BigDecimal b(String s) { return new BigDecimal(s); }

    @Test
    void onlyTypesWithAnAccountArePosted() {
        var p = PosCashMovesRules.plan(b("40"), b("500"), true, false);
        assertThat(p.paidOut()).isEqualByComparingTo("40");
        assertThat(p.drop()).isEqualByComparingTo("0");
        assertThat(p.total()).isEqualByComparingTo("40");
    }

    @Test
    void bothTypesAddUp() {
        assertThat(PosCashMovesRules.plan(b("40"), b("500"), true, true).total()).isEqualByComparingTo("540");
    }

    @Test
    void nothingToPostGivesNull() {
        assertThat(PosCashMovesRules.plan(null, null, true, true)).isNull();
        assertThat(PosCashMovesRules.plan(b("40"), b("5"), false, false)).isNull();
    }

    @Test
    void accountCodesAreChecked() {
        assertThat(PosCashMovesRules.codeProblem(null)).isNull();
        assertThat(PosCashMovesRules.codeProblem("  ")).isNull();
        assertThat(PosCashMovesRules.codeProblem("6100-A")).isNull();
        assertThat(PosCashMovesRules.codeProblem("61 00")).isNotNull();
        assertThat(PosCashMovesRules.codeProblem("1".repeat(21))).isNotNull();
    }
}
