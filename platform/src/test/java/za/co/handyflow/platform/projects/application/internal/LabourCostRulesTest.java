package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.projects.application.internal.LabourCostRules.Assignment;
import za.co.handyflow.platform.projects.application.internal.LabourCostRules.Line;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LabourCostRulesTest {

    static final LocalDate DAY = LocalDate.of(2026, 12, 11);
    UUID taskA = UUID.randomUUID(), taskB = UUID.randomUUID();

    private static BigDecimal r(String s) { return new BigDecimal(s); }

    @Test void aProjectWideRateAppliesToAnyTask() {
        assertEquals(Optional.of(r("250")), LabourCostRules.rate(List.of(new Assignment(null, null, null, r("250"))), taskA, DAY));
    }

    @Test void aRateForTheSameTaskBeatsAProjectWideRate() {
        var list = List.of(new Assignment(null, null, null, r("250")), new Assignment(taskA, null, null, r("300")));
        assertEquals(Optional.of(r("300")), LabourCostRules.rate(list, taskA, DAY));
        assertEquals(Optional.of(r("250")), LabourCostRules.rate(list, taskB, DAY));
    }

    @Test void aRateForAnotherTaskNeverApplies() {
        assertTrue(LabourCostRules.rate(List.of(new Assignment(taskB, null, null, r("300"))), taskA, DAY).isEmpty());
    }

    @Test void onlyAssignmentsCoveringTheDayCount() {
        var past = new Assignment(null, DAY.minusDays(30), DAY.minusDays(1), r("200"));
        var future = new Assignment(null, DAY.plusDays(1), null, r("400"));
        var current = new Assignment(null, DAY.minusDays(5), DAY.plusDays(5), r("250"));
        assertEquals(Optional.of(r("250")), LabourCostRules.rate(List.of(past, future, current), null, DAY));
        assertTrue(LabourCostRules.rate(List.of(past, future), null, DAY).isEmpty());
    }

    @Test void noRateOrAZeroRateMeansNoCost() {
        assertTrue(LabourCostRules.rate(List.of(new Assignment(null, null, null, null)), null, DAY).isEmpty());
        assertTrue(LabourCostRules.rate(List.of(new Assignment(null, null, null, BigDecimal.ZERO)), null, DAY).isEmpty());
        assertTrue(LabourCostRules.rate(List.of(), null, DAY).isEmpty());
    }

    @Test void theLatestStartWinsAmongEquals() {
        var older = new Assignment(null, DAY.minusDays(60), null, r("200"));
        var newer = new Assignment(null, DAY.minusDays(10), null, r("220"));
        assertEquals(Optional.of(r("220")), LabourCostRules.rate(List.of(older, newer), null, DAY));
    }

    @Test void amountIsHoursTimesRateToTheCent() {
        assertEquals(r("875.00"), LabourCostRules.amount(r("3.5"), r("250")));
        assertEquals(r("33.33"), LabourCostRules.amount(r("0.25"), r("133.33")));
    }

    @Test void theFirstLabourLineIsChosenAndNoLabourLineMeansNone() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), m = UUID.randomUUID();
        assertEquals(Optional.of(b), LabourCostRules.labourLine(List.of(new Line(m, "MATERIALS", 0), new Line(a, "LABOUR", 5), new Line(b, "labour", 2))));
        assertTrue(LabourCostRules.labourLine(List.of(new Line(m, "MATERIALS", 0))).isEmpty());
    }

    @Test void theKeyIsStablePerEntry() {
        UUID id = UUID.randomUUID();
        assertEquals("TIME:" + id + ":approved", LabourCostRules.idempotencyKey(id));
    }
}
