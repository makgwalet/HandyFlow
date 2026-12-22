package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.OvertimeDetailRules.Claim;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OvertimeDetailRulesTest {
    private static BigDecimal d(String v) { return new BigDecimal(v); }
    private static Claim c(String kind, int minutes, String mult, String amount) { return new Claim(kind, minutes, d(mult), d(amount)); }

    @Test
    void daysAtTheSameRateAreAddedTogether() {
        String s = OvertimeDetailRules.detail(List.of(c("OVERTIME", 90, "1.5", "100"), c("OVERTIME", 60, "1.50", "70"), c("OVERTIME", 45, "2", "60")), d("230.00"));
        assertThat(s).isEqualTo("2 h 30 min at 1.5 times the hourly rate; 45 min at 2 times the hourly rate");
    }

    @Test
    void sundayWorkIsNamedAndComesAfterOvertime() {
        String s = OvertimeDetailRules.detail(List.of(c("SUNDAY", 240, "1.5", "300"), c("OVERTIME", 120, "1.5", "150")), d("450"));
        assertThat(s).isEqualTo("2 h at 1.5 times the hourly rate; Sunday work 4 h at 1.5 times the hourly rate");
    }

    @Test
    void nothingIsPrintedWhenTheClaimsDoNotAddUpToThePayslip() {
        assertThat(OvertimeDetailRules.detail(List.of(c("OVERTIME", 60, "1.5", "100")), d("100.02")) == null).isTrue();
        assertThat(OvertimeDetailRules.detail(List.of(c("OVERTIME", 60, "1.5", "100")), d("99.98")) == null).isTrue();
        assertThat(OvertimeDetailRules.detail(List.of(c("OVERTIME", 60, "1.5", "100")), d("100.01")) != null).isTrue();
        assertThat(OvertimeDetailRules.detail(List.of(c("OVERTIME", 60, "1.5", "100")), d("99.99")) != null).isTrue();
        assertThat(OvertimeDetailRules.detail(List.of(c("OVERTIME", 60, "1.5", "100")), d("250")) == null).isTrue();
    }

    @Test
    void nothingIsPrintedForNoClaimsNoAmountOrBadData() {
        assertThat(OvertimeDetailRules.detail(null, d("1")) == null).isTrue();
        assertThat(OvertimeDetailRules.detail(List.of(), d("1")) == null).isTrue();
        assertThat(OvertimeDetailRules.detail(List.of(c("OVERTIME", 60, "1.5", "100")), null) == null).isTrue();
        assertThat(OvertimeDetailRules.detail(List.of(c("OVERTIME", 0, "1.5", "100")), d("100")) == null).isTrue();
        assertThat(OvertimeDetailRules.detail(List.of(new Claim("OVERTIME", 60, null, d("100"))), d("100")) == null).isTrue();
    }

    @Test
    void durationsReadNaturally() {
        assertThat(OvertimeDetailRules.duration(5)).isEqualTo("5 min");
        assertThat(OvertimeDetailRules.duration(60)).isEqualTo("1 h");
        assertThat(OvertimeDetailRules.duration(61)).isEqualTo("1 h 1 min");
        assertThat(OvertimeDetailRules.duration(600)).isEqualTo("10 h");
    }
}
