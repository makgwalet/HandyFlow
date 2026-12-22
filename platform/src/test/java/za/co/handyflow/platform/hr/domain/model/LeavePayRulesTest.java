package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class LeavePayRulesTest {

    private static final LeavePayRules.Rule FULL = new LeavePayRules.Rule("FULL", null);
    private static final LeavePayRules.Rule NONE = new LeavePayRules.Rule("NONE", null);
    private static LeavePayRules.Rule pct(String p) { return new LeavePayRules.Rule("PERCENT", new BigDecimal(p)); }

    @Test
    @DisplayName("Until a company chooses, every leave type is paid in full")
    void defaultIsFullPay() {
        for (String t : LeavePayRules.RULE_TYPES) assertThat(LeavePayRules.deductedShare(t, Map.of()).signum()).isEqualTo(0);
        assertThat(LeavePayRules.deductedShare(null).signum()).isEqualTo(0);
        assertThat(LeavePayRules.anyDeduction(Map.of())).isFalse();
        assertThat(LeavePayRules.anyDeduction(null)).isFalse();
        assertThat(LeavePayRules.deductedTypes(Map.of()).isEmpty()).isTrue();
    }

    @Test
    @DisplayName("Not paid takes off everything; a percentage takes off what is left of it")
    void shares() {
        assertThat(LeavePayRules.deductedShare(NONE).compareTo(BigDecimal.ONE) == 0).isTrue();
        assertThat(LeavePayRules.deductedShare(pct("60")).compareTo(new BigDecimal("0.4")) == 0).isTrue();
        assertThat(LeavePayRules.deductedShare(pct("33.33")).compareTo(new BigDecimal("0.6667")) == 0).isTrue();
        assertThat(LeavePayRules.deductedShare(FULL).signum()).isEqualTo(0);
    }

    @Test
    @DisplayName("A chosen rule applies only to its own leave type, and unpaid or paid leave has no rule here")
    void perType() {
        Map<String, LeavePayRules.Rule> rules = Map.of("MATERNITY", NONE, "UNPAID", NONE, "ANNUAL", NONE);
        assertThat(LeavePayRules.deductedShare("MATERNITY", rules).signum() > 0).isTrue();
        assertThat(LeavePayRules.deductedShare("PATERNITY", rules).signum()).isEqualTo(0);
        assertThat(LeavePayRules.deductedShare("UNPAID", rules).signum()).isEqualTo(0);
        assertThat(LeavePayRules.deductedShare("ANNUAL", rules).signum()).isEqualTo(0);
        assertThat(LeavePayRules.deductedTypes(rules).size()).isEqualTo(1);
        assertThat(LeavePayRules.deductedTypes(rules).get(0)).isEqualTo("MATERNITY");
        assertThat(LeavePayRules.anyDeduction(rules)).isTrue();
        assertThat(LeavePayRules.anyDeduction(Map.of("STUDY", FULL))).isFalse();
    }

    @Test
    @DisplayName("A rule must name a leave type that has one, a mode, and a sensible percentage")
    void validation() {
        assertThat(LeavePayRules.problem("MATERNITY", "NONE", null) == null).isTrue();
        assertThat(LeavePayRules.problem("PARENTAL", "PERCENT", new BigDecimal("60")) == null).isTrue();
        assertThat(LeavePayRules.problem("UNPAID", "FULL", null) != null).isTrue();
        assertThat(LeavePayRules.problem("ANNUAL", "FULL", null) != null).isTrue();
        assertThat(LeavePayRules.problem(null, "FULL", null) != null).isTrue();
        assertThat(LeavePayRules.problem("STUDY", "HALF", null) != null).isTrue();
        assertThat(LeavePayRules.problem("STUDY", null, null) != null).isTrue();
        assertThat(LeavePayRules.problem("STUDY", "PERCENT", null) != null).isTrue();
        assertThat(LeavePayRules.problem("STUDY", "PERCENT", BigDecimal.ZERO) != null).isTrue();
        assertThat(LeavePayRules.problem("STUDY", "PERCENT", new BigDecimal("100")) != null).isTrue();
        assertThat(LeavePayRules.problem("STUDY", "PERCENT", new BigDecimal("-5")) != null).isTrue();
        assertThat(LeavePayRules.problem("STUDY", "PERCENT", new BigDecimal("0.01")) == null).isTrue();
        assertThat(LeavePayRules.problem("STUDY", "PERCENT", new BigDecimal("99.99")) == null).isTrue();
        assertThat(LeavePayRules.problem("STUDY", "FULL", new BigDecimal("50")) != null).isTrue();
        assertThat(LeavePayRules.problem("STUDY", "NONE", new BigDecimal("50")) != null).isTrue();
    }

    @Test
    @DisplayName("Parental leave is a known leave type that HR grants days for, like study leave")
    void parentalType() {
        assertThat(LeaveRules.isKnown("PARENTAL")).isTrue();
        assertThat(LeaveRules.isCapped("PARENTAL")).isTrue();
        assertThat(LeaveRules.isCapped("MATERNITY")).isFalse();
        assertThat(LeaveRules.TYPES.contains("UNPAID")).isTrue();
    }

    @Test
    @DisplayName("The summary words each rule")
    void wording() {
        assertThat(LeavePayRules.describe(null)).isEqualTo("Paid in full");
        assertThat(LeavePayRules.describe(NONE)).isEqualTo("Not paid");
        assertThat(LeavePayRules.describe(pct("60.00"))).isEqualTo("Paid at 60% of pay");
        assertThat(LeavePayRules.describe(pct("33.5"))).isEqualTo("Paid at 33.5% of pay");
    }
}
