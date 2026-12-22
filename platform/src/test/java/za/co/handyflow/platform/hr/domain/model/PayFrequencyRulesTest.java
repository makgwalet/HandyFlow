package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** "BI_WEEKLY" was offered on screen but never accepted by the database; it means fortnightly (audit loose end). */
class PayFrequencyRulesTest {

    @Test
    void biWeeklyMeansFortnightlyAndOtherValuesAreLeftAlone() {
        assertThat("FORTNIGHTLY".equals(EmployeeChangeRules.normaliseFrequency("BI_WEEKLY"))).isTrue();
        assertThat("FORTNIGHTLY".equals(EmployeeChangeRules.normaliseFrequency(" bi_weekly "))).isTrue();
        assertThat("FORTNIGHTLY".equals(EmployeeChangeRules.normaliseFrequency("BIWEEKLY"))).isTrue();
        assertThat("FORTNIGHTLY".equals(EmployeeChangeRules.normaliseFrequency("fortnightly"))).isTrue();
        assertThat("MONTHLY".equals(EmployeeChangeRules.normaliseFrequency("monthly"))).isTrue();
        assertThat("WEEKLY".equals(EmployeeChangeRules.normaliseFrequency("WEEKLY"))).isTrue();
        assertThat("DAILY".equals(EmployeeChangeRules.normaliseFrequency("daily"))).isTrue();
    }

    @Test
    void blankMeansNoFrequency() {
        assertThat(EmployeeChangeRules.normaliseFrequency(null) == null).isTrue();
        assertThat(EmployeeChangeRules.normaliseFrequency("  ") == null).isTrue();
    }

    @Test
    void theCheckAcceptsBiWeeklyButStillRefusesUnknownFrequencies() {
        BigDecimal pay = new BigDecimal("10000");
        assertThat(EmployeeChangeRules.compensationProblem(pay, null, null, null, "BI_WEEKLY") == null).isTrue();
        assertThat(EmployeeChangeRules.compensationProblem(pay, null, null, null, "FORTNIGHTLY") == null).isTrue();
        assertThat(EmployeeChangeRules.compensationProblem(pay, null, null, null, "DAILY") != null).isTrue();
    }
}
