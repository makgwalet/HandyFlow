package za.co.handyflow.platform.billing.invoicing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RetryPlanTest {

    static final LocalDate DUE = LocalDate.of(2027, 2, 27);

    @Test @DisplayName("The due date, then 1, 3 and 5 days after the first failure, across the end of February")
    void plan() {
        assertEquals(DUE, RetryPlan.next(DUE, List.of()));
        assertEquals(LocalDate.of(2027, 2, 28), RetryPlan.next(DUE, List.of(DUE)));
        assertEquals(LocalDate.of(2027, 3, 2), RetryPlan.next(DUE, List.of(DUE, DUE.plusDays(1))));
        assertEquals(LocalDate.of(2027, 3, 4), RetryPlan.next(DUE, List.of(DUE, DUE.plusDays(1), DUE.plusDays(3))));
        assertNull(RetryPlan.next(DUE, List.of(DUE, DUE.plusDays(1), DUE.plusDays(3), DUE.plusDays(5))));
    }

    @Test @DisplayName("After days without a run it never tries twice on one day")
    void late() { assertEquals(DUE.plusDays(5), RetryPlan.next(DUE, List.of(DUE, DUE.plusDays(4)))); }
}
