package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.time.LocalDate;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class OnboardingAndSlaRulesTest {
    private static OnboardingRules.Facts facts(boolean paye, int emps, int missing, boolean consultant, boolean reviewer) {
        return new OnboardingRules.Facts(true, paye, true, false, true, true, emps, missing, consultant, reviewer, false);
    }

    @Test void completeWhenAllRequiredDone() {
        List<OnboardingRules.Step> s = OnboardingRules.checklist(facts(true, 3, 0, true, true));
        assertTrue(OnboardingRules.complete(s));
        assertEquals("8 of 8 required steps done", OnboardingRules.summary(s));
    }
    @Test void optionalStepsDoNotBlock() {
        List<OnboardingRules.Step> s = OnboardingRules.checklist(facts(true, 3, 0, true, true));
        assertFalse(s.stream().filter(x -> x.key().equals("SDL")).findFirst().get().done());
        assertTrue(OnboardingRules.complete(s));
    }
    @Test void missingStepsAreListedInOrder() {
        List<OnboardingRules.Step> s = OnboardingRules.checklist(facts(false, 0, 0, false, true));
        List<String> keys = OnboardingRules.missingRequired(s).stream().map(OnboardingRules.Step::key).toList();
        assertEquals(List.of("PAYE", "EMPLOYEES", "EMPLOYEE_DETAILS", "CONSULTANT"), keys);
    }
    @Test void employeesMissingDetailsBlock() {
        List<OnboardingRules.Step> s = OnboardingRules.checklist(facts(true, 4, 2, true, true));
        assertFalse(OnboardingRules.complete(s));
        assertTrue(OnboardingRules.missingRequired(s).get(0).hint().contains("2 employee"));
    }

    private static final LocalDate PAY = LocalDate.of(2026, 12, 25);
    @Test void cutoffIsDaysBeforePayDate() {
        assertEquals(LocalDate.of(2026, 12, 21), SlaRules.cutoff(PAY, 4));
        assertNull(SlaRules.cutoff(PAY, null));
    }
    @Test void stepStates() {
        LocalDate cut = LocalDate.of(2026, 12, 21);
        assertEquals(SlaRules.NOT_SET, SlaRules.step(null, null, cut));
        assertEquals(SlaRules.MET, SlaRules.step(cut, cut, cut.plusDays(5)));
        assertEquals(SlaRules.BREACHED, SlaRules.step(cut, cut.plusDays(1), cut.plusDays(5)));
        assertEquals(SlaRules.BREACHED, SlaRules.step(cut, null, cut.plusDays(1)));
        assertEquals(SlaRules.DUE_SOON, SlaRules.step(cut, null, cut));
        assertEquals(SlaRules.DUE_SOON, SlaRules.step(cut, null, cut.minusDays(1)));
        assertEquals(SlaRules.PENDING, SlaRules.step(cut, null, cut.minusDays(2)));
    }
    @Test void evaluateWithoutClientApproval() {
        SlaRules.Result r = SlaRules.evaluate(PAY, new SlaRules.Targets(5, 3, 2), PAY.minusDays(10), null, false, null);
        assertEquals(SlaRules.NOT_TRACKED, r.inputs());
        assertEquals(SlaRules.PENDING, r.review());
        assertEquals(SlaRules.NOT_APPLICABLE, r.approval());
        assertFalse(r.breached());
    }
    @Test void evaluateBreachedReview() {
        SlaRules.Result r = SlaRules.evaluate(PAY, new SlaRules.Targets(null, 3, 2), PAY.minusDays(1), null, true, null);
        assertEquals(SlaRules.NOT_SET, r.inputs());
        assertEquals(SlaRules.BREACHED, r.review());
        assertEquals(SlaRules.BREACHED, r.approval());
        assertTrue(r.breached());
    }
    @Test void noTargetsMeansNothingToBreach() {
        SlaRules.Result r = SlaRules.evaluate(PAY, new SlaRules.Targets(null, null, null), PAY.plusDays(3), null, true, null);
        assertFalse(r.breached());
        assertFalse(new SlaRules.Targets(null, null, null).any());
    }
    @Test void inputsAreTrackedOnceAnInputPeriodExists() {
        SlaRules.Targets t = new SlaRules.Targets(5, null, null);
        LocalDate cut = PAY.minusDays(5);
        assertEquals(SlaRules.NOT_TRACKED, SlaRules.evaluate(PAY, t, cut, null, false, null).inputs());
        assertEquals(SlaRules.MET, SlaRules.evaluate(PAY, t, cut.plusDays(3), null, false, null, true, cut.minusDays(1)).inputs());
        assertEquals(SlaRules.BREACHED, SlaRules.evaluate(PAY, t, cut.plusDays(3), null, false, null, true, cut.plusDays(1)).inputs());
        assertEquals(SlaRules.BREACHED, SlaRules.evaluate(PAY, t, cut.plusDays(1), null, false, null, true, null).inputs());
        assertEquals(SlaRules.PENDING, SlaRules.evaluate(PAY, t, cut.minusDays(4), null, false, null, true, null).inputs());
    }
}
