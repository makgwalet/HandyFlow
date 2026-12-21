package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PayRunSafetyRulesTest {

    @Test
    void onlyMonthlyCountsAsMonthly() {
        assertThat(PayRunSafetyRules.isMonthly("MONTHLY")).isTrue();
        for (String other : new String[]{"WEEKLY", "FORTNIGHTLY", "BI_WEEKLY", "monthly", "", null}) assertThat(PayRunSafetyRules.isMonthly(other)).isFalse();
    }

    @Test
    void aPeriodSharedWithAnotherRunIsRefused() {
        assertThat(PayRunSafetyRules.overlapProblem(0)).isNull();
        assertThat(PayRunSafetyRules.overlapProblem(1)).contains("already covers part of this period");
        assertThat(PayRunSafetyRules.overlapProblem(5)).isNotNull();
    }

    @Test
    void theRefusalNamesTheEmployeesAndCountsThem() {
        assertThat(PayRunSafetyRules.nonMonthlyProblem(null)).isNull();
        assertThat(PayRunSafetyRules.nonMonthlyProblem(List.of())).isNull();
        String one = PayRunSafetyRules.nonMonthlyProblem(List.of("Jane (E1, WEEKLY)"));
        assertThat(one).contains("1 employee is not paid monthly").contains("Jane (E1, WEEKLY)").contains("Change them to monthly pay");
        List<String> many = new ArrayList<>();
        for (int i = 1; i <= 12; i++) many.add("P" + i);
        String text = PayRunSafetyRules.nonMonthlyProblem(many);
        assertThat(text).contains("12 employees are not paid monthly").contains("P10").contains("and 2 more");
        assertThat(text.contains("P11")).isFalse();
        assertThat(PayRunSafetyRules.nonMonthlyProblem(many.subList(0, 10)).contains("more")).isFalse();
    }
}
