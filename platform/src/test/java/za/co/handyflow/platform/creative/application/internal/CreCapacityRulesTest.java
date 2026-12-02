package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreCapacityRulesTest {

    // Wednesday 2 December 2026; its Monday is 30 November.
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);
    private static final BigDecimal H40 = new BigDecimal("40");
    private final UUID anna = UUID.randomUUID();
    private final UUID ben = UUID.randomUUID();

    private static CreCapacityRules.OpenTask task(UUID who, LocalDate due, String hours) {
        return new CreCapacityRules.OpenTask(who, due, hours == null ? null : new BigDecimal(hours));
    }

    @Test @DisplayName("The week starts on Monday")
    void monday() {
        assertThat(CreCapacityRules.monday(TODAY)).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(CreCapacityRules.monday(LocalDate.of(2026, 12, 6))).isEqualTo(LocalDate.of(2026, 11, 30));
        assertThat(CreCapacityRules.monday(LocalDate.of(2026, 12, 7))).isEqualTo(LocalDate.of(2026, 12, 7));
    }

    @Test @DisplayName("Tasks land in the week they are due; late, undated and far-off tasks are kept apart")
    void buckets() {
        var loads = CreCapacityRules.loads(List.of(
                task(anna, LocalDate.of(2026, 12, 2), "5"),    // today: week 0
                task(anna, LocalDate.of(2026, 12, 8), "10"),   // next week: week 1
                task(anna, LocalDate.of(2026, 12, 1), "3"),    // before today: overdue
                task(anna, null, "2"),                          // no date
                task(anna, LocalDate.of(2027, 2, 1), "8")),     // beyond the last week
                TODAY, 4, H40);
        var a = loads.get(0);
        assertThat(a.weeks().get(0)).isEqualByComparingTo("5");
        assertThat(a.weeks().get(1)).isEqualByComparingTo("10");
        assertThat(a.overdue()).isEqualByComparingTo("3");
        assertThat(a.noDate()).isEqualByComparingTo("2");
        assertThat(a.later()).isEqualByComparingTo("8");
        assertThat(a.openTasks()).isEqualTo(5);
    }

    @Test @DisplayName("A task with no estimate counts as a task but adds no hours, and is counted")
    void noEstimate() {
        var l = CreCapacityRules.loads(List.of(task(anna, LocalDate.of(2026, 12, 3), null)), TODAY, 2, H40).get(0);
        assertThat(l.weeks().get(0)).isEqualByComparingTo("0");
        assertThat(l.withoutEstimate()).isEqualTo(1);
        assertThat(l.openTasks()).isEqualTo(1);
    }

    @Test @DisplayName("A week over the hours per week marks the person overloaded; exactly the hours does not")
    void overloaded() {
        var over = CreCapacityRules.loads(List.of(task(anna, LocalDate.of(2026, 12, 3), "41")), TODAY, 2, H40).get(0);
        var exact = CreCapacityRules.loads(List.of(task(anna, LocalDate.of(2026, 12, 3), "40")), TODAY, 2, H40).get(0);
        assertThat(over.overloaded()).isTrue();
        assertThat(exact.overloaded()).isFalse();
    }

    @Test @DisplayName("The busiest person is first and the unassigned row is last and never overloaded")
    void ordering() {
        var loads = CreCapacityRules.loads(List.of(
                task(anna, LocalDate.of(2026, 12, 3), "5"),
                task(ben, LocalDate.of(2026, 12, 3), "30"),
                task(null, LocalDate.of(2026, 12, 3), "90")), TODAY, 2, H40);
        assertThat(loads).extracting(CreCapacityRules.Load::person).containsExactly(ben, anna, null);
        assertThat(loads.get(2).overloaded()).isFalse();
    }
}
