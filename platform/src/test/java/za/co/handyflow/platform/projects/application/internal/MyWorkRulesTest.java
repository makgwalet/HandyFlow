package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.projects.application.internal.MyWorkRules.*;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class MyWorkRulesTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 11);

    private Item item(String ref, LocalDate due) {
        return MyWorkRules.item(Kind.TASK, UUID.randomUUID(), UUID.randomUUID(), "Mall", ref, "t", "OPEN", due, TODAY);
    }

    @Test void bucketsByDueDate() {
        assertEquals(Bucket.NO_DATE, MyWorkRules.bucket(null, TODAY));
        assertEquals(Bucket.OVERDUE, MyWorkRules.bucket(TODAY.minusDays(1), TODAY));
        assertEquals(Bucket.TODAY, MyWorkRules.bucket(TODAY, TODAY));
        assertEquals(Bucket.SOON, MyWorkRules.bucket(TODAY.plusDays(1), TODAY));
        assertEquals(Bucket.SOON, MyWorkRules.bucket(TODAY.plusDays(7), TODAY));
        assertEquals(Bucket.LATER, MyWorkRules.bucket(TODAY.plusDays(8), TODAY));
    }

    @Test void mostUrgentFirstAndLongestOverdueOnTop() {
        List<Item> out = MyWorkRules.sorted(List.of(
                item("later", TODAY.plusDays(30)), item("none", null), item("today", TODAY),
                item("over-3", TODAY.minusDays(3)), item("over-10", TODAY.minusDays(10)), item("soon", TODAY.plusDays(2))));
        assertEquals(List.of("over-10", "over-3", "today", "soon", "later", "none"), out.stream().map(Item::ref).toList());
    }

    @Test void sameDateIsOrderedByReferenceSoTheListDoesNotJump() {
        List<Item> out = MyWorkRules.sorted(List.of(item("B-2", TODAY), item("A-1", TODAY), item(null, TODAY)));
        assertEquals(java.util.Arrays.asList(null, "A-1", "B-2"), out.stream().map(Item::ref).toList());
    }

    @Test void countsPerBucket() {
        List<Item> in = List.of(item("a", TODAY.minusDays(1)), item("b", TODAY.minusDays(2)), item("c", TODAY));
        assertEquals(2, MyWorkRules.count(in, Bucket.OVERDUE));
        assertEquals(1, MyWorkRules.count(in, Bucket.TODAY));
        assertEquals(0, MyWorkRules.count(in, Bucket.SOON));
    }
}
