package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReminderPlanTest {
    @Test void parses_and_cleans() {
        assertEquals(List.of(3, 10, 21), ReminderPlan.parse("21, 3 ,10,10,x,-4"));
        assertEquals(ReminderPlan.DEFAULT_STEPS, ReminderPlan.parse(""));
        assertEquals(ReminderPlan.DEFAULT_STEPS, ReminderPlan.parse(null));
        assertEquals(6, ReminderPlan.parse("1,2,3,4,5,6,7,8").size());
    }

    @Test void only_the_most_advanced_due_step_is_sent_and_never_twice() {
        List<Integer> s = List.of(3, 10, 21);
        assertEquals(0, ReminderPlan.stepDue(2, s, 0));
        assertEquals(1, ReminderPlan.stepDue(3, s, 0));
        assertEquals(0, ReminderPlan.stepDue(9, s, 1));
        assertEquals(2, ReminderPlan.stepDue(10, s, 1));
        assertEquals(3, ReminderPlan.stepDue(40, s, 0));    // switched on late: one email, the last step
        assertEquals(0, ReminderPlan.stepDue(40, s, 3));
    }

    @Test void tone_gets_firmer() {
        assertEquals("FRIENDLY", ReminderPlan.tone(1, 3));
        assertEquals("FIRM", ReminderPlan.tone(2, 3));
        assertEquals("FINAL", ReminderPlan.tone(3, 3));
        assertEquals("FIRM", ReminderPlan.tone(2, 2));
    }
}
