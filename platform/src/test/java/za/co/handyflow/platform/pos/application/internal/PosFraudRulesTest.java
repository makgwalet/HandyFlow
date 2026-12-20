package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosFraudRulesTest {
    private static BigDecimal b(String s) { return new BigDecimal(s); }

    private static PosFraudRules.Row row(String n, int s, String st, String d, int rf, String rt, int v, String vt, int p, String pt, int sh) {
        return new PosFraudRules.Row(n, n, s, b(st), b(d), rf, b(rt), v, b(vt), p, b(pt), sh, b("0"));
    }

    private final PosFraudRules.Row ann = row("Ann", 100, "10000", "100", 1, "100", 0, "0", 0, "0", 0);
    private final PosFraudRules.Row bob = row("Bob", 100, "10000", "3000", 8, "1500", 5, "600", 4, "800", 2);
    private final PosFraudRules.Row cy = row("Cy", 2, "300", "100", 2, "300", 3, "300", 0, "0", 0);
    private final PosFraudRules.Row all = PosFraudRules.total(List.of(ann, bob, cy));

    @Test void aNormalCashierIsNotFlagged() {
        assertThat(PosFraudRules.flags(ann, all)).isEmpty();
    }

    @Test void aCashierWhoStandsOutOnEverythingGetsEveryReason() {
        assertThat(PosFraudRules.flags(bob, all)).hasSize(5);
    }

    @Test void tooLittleActivityNeverFlagsRatios() {
        assertThat(PosFraudRules.flags(cy, all)).isEmpty();
    }

    @Test void csvCellsAreQuotedAndFormulasDefused() {
        assertThat(PosCsv.cell("a,b")).isEqualTo("\"a,b\"");
        assertThat(PosCsv.cell("=1+1")).startsWith("'=");
        assertThat(PosCsv.cell("-5.00")).isEqualTo("-5.00");
        assertThat(PosCsv.cell("-cmd")).startsWith("'-");
        assertThat(PosCsv.cell(null)).isEmpty();
        assertThat(PosCsv.row(List.of("a", 1, "b,c"))).isEqualTo("a,1,\"b,c\"\r\n");
    }

    @Test void theDateRangeIsChecked() {
        java.time.LocalDate d = java.time.LocalDate.of(2026, 12, 1);
        assertThat(PosReportRangeRules.problem(d, d)).isNull();
        assertThat(PosReportRangeRules.problem(d, d.minusDays(1))).isNotNull();
        assertThat(PosReportRangeRules.problem(d, d.plusDays(365))).isNull();
        assertThat(PosReportRangeRules.problem(d, d.plusDays(366))).isNotNull();
        assertThat(PosReportRangeRules.problem(null, d)).isNotNull();
    }
}
