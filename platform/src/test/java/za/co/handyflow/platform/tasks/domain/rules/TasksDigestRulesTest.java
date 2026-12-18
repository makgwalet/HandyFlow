package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.tasks.domain.rules.TasksDigestRules.Item;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class TasksDigestRulesTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 18);

    private static Item item(String title, LocalDate due) {
        return new Item(UUID.randomUUID(), UUID.randomUUID(), title, due);
    }

    @Test
    void nothingDueMeansNoDigest() {
        assertThat(TasksDigestRules.build(List.of(), TODAY)).isNull();
        assertThat(TasksDigestRules.build(null, TODAY)).isNull();
        assertThat(TasksDigestRules.build(List.of(item("Later", TODAY.plusDays(4)), item("No date", null)), TODAY)).isNull();
    }

    @Test
    void countsOverdueTodayAndComingUp() {
        var d = TasksDigestRules.build(List.of(item("A", TODAY.minusDays(2)), item("B", TODAY), item("C", TODAY.plusDays(3))), TODAY);
        assertThat(d.overdue()).isEqualTo(1);
        assertThat(d.dueToday()).isEqualTo(1);
        assertThat(d.comingUp()).isEqualTo(1);
        assertThat(d.title()).isEqualTo("Your tasks: 1 overdue, 1 due today, 1 coming up");
    }

    @Test
    void listsMostOverdueFirstWithPlainWording() {
        var d = TasksDigestRules.build(List.of(item("Tomorrow job", TODAY.plusDays(1)), item("Old job", TODAY.minusDays(1)),
                item("Older job", TODAY.minusDays(5))), TODAY);
        String[] lines = d.message().split("\n");
        assertThat(lines[0]).isEqualTo("• Older job — 5 days overdue");
        assertThat(lines[1]).isEqualTo("• Old job — 1 day overdue");
        assertThat(lines[2]).isEqualTo("• Tomorrow job — due tomorrow");
    }

    @Test
    void longListsAreCutWithACountOfTheRest() {
        List<Item> many = new ArrayList<>();
        for (int n = 0; n < 13; n++) many.add(item("T" + n, TODAY.minusDays(1)));
        var d = TasksDigestRules.build(many, TODAY);
        assertThat(d.message().split("\n")).hasSize(11);
        assertThat(d.message()).endsWith("and 3 more");
        assertThat(d.overdue()).isEqualTo(13);
    }

    @Test
    void titleOnlyNamesGroupsThatHaveTasks() {
        var d = TasksDigestRules.build(List.of(item("A", TODAY)), TODAY);
        assertThat(d.title()).isEqualTo("Your tasks: 1 due today");
    }
}
