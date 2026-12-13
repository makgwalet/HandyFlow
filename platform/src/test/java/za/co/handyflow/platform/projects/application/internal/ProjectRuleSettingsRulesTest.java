package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.projects.application.internal.ProjectRuleSettingsRules.*;

import static org.junit.jupiter.api.Assertions.*;

class ProjectRuleSettingsRulesTest {
    static final Values DEFAULTS = new Values(false, true, true, true, "MON,TUE,WED,THU,FRI", java.math.BigDecimal.ZERO);

    @Test
    void noRowMeansServerDefaults() {
        assertEquals(DEFAULTS, ProjectRuleSettingsRules.resolve(null, DEFAULTS));
        assertEquals(DEFAULTS, ProjectRuleSettingsRules.resolve(Overrides.NONE, DEFAULTS));
    }

    @Test
    void aCompanyChoiceBeatsTheDefaultOnlyWhereMade() {
        Values v = ProjectRuleSettingsRules.resolve(new Overrides(true, false, null, null, "MON,TUE,WED,THU,FRI,SAT", null), DEFAULTS);
        assertTrue(v.requireApprovalGate());
        assertFalse(v.allowSelfApprovalProjects());
        assertTrue(v.allowSelfApprovalChanges());
        assertEquals("MON,TUE,WED,THU,FRI,SAT", v.workingDays());
    }

    @Test
    void blankWorkingDaysFallBackToDefault() {
        assertEquals(DEFAULTS.workingDays(), ProjectRuleSettingsRules.resolve(new Overrides(null, null, null, null, "  ", null), DEFAULTS).workingDays());
    }

    @Test
    void workingDaysAreTidiedAndPutInWeekOrder() {
        assertEquals("MON,WED,SAT", ProjectRuleSettingsRules.normaliseWorkingDays("saturday, Mon,wednesday, mon"));
    }

    @Test
    void badWorkingDaysAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> ProjectRuleSettingsRules.normaliseWorkingDays(""));
        assertThrows(IllegalArgumentException.class, () -> ProjectRuleSettingsRules.normaliseWorkingDays("MON,FUNDAY"));
        assertThrows(IllegalArgumentException.class, () -> ProjectRuleSettingsRules.normaliseWorkingDays(" , "));
    }

    @Test
    void markupIsKeptBetweenZeroAndFiveHundred() {
        assertEquals(new java.math.BigDecimal("12.50"), ProjectRuleSettingsRules.checkMarkup(new java.math.BigDecimal("12.5")));
        assertEquals(new java.math.BigDecimal("0.00"), ProjectRuleSettingsRules.checkMarkup(null));
        assertThrows(IllegalArgumentException.class, () -> ProjectRuleSettingsRules.checkMarkup(new java.math.BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class, () -> ProjectRuleSettingsRules.checkMarkup(new java.math.BigDecimal("501")));
    }
}
