package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ComplianceAlertRulesTest {
    @Test
    void earlyWarnings() {
        for (int d : new int[]{60, 30, 14, 7, 3, 1}) assertThat(ComplianceAlertRules.alertToday(d)).as("day " + d).isTrue();
        for (int d : new int[]{90, 59, 45, 29, 10, 6, 5, 4, 2}) assertThat(ComplianceAlertRules.alertToday(d)).as("day " + d).isFalse();
    }

    @Test
    void theDayItExpiresIsNotSilent() {
        assertThat(ComplianceAlertRules.alertToday(0)).isTrue();
    }

    @Test
    void expiredRemindsWeekly() {
        assertThat(ComplianceAlertRules.alertToday(-1)).isFalse();
        assertThat(ComplianceAlertRules.alertToday(-6)).isFalse();
        assertThat(ComplianceAlertRules.alertToday(-7)).isTrue();
        assertThat(ComplianceAlertRules.alertToday(-14)).isTrue();
        assertThat(ComplianceAlertRules.alertToday(-15)).isFalse();
    }

    @Test
    void wording() {
        assertThat(ComplianceAlertRules.when(0)).isEqualTo("expires today");
        assertThat(ComplianceAlertRules.when(1)).isEqualTo("expires tomorrow");
        assertThat(ComplianceAlertRules.when(30)).isEqualTo("expires in 30 days");
        assertThat(ComplianceAlertRules.when(-14)).isEqualTo("expired 14 days ago");
        assertThat(ComplianceAlertRules.headline(-14)).isEqualTo("EXPIRED 14 days ago");
        assertThat(ComplianceAlertRules.headline(7)).isEqualTo("expiring in 7 days");
    }
}
