package za.co.handyflow.platform.projects.application.internal;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * "What is waiting on me": one list across projects. Pure, so the ordering and the due buckets can be tested alone.
 * Overdue first (the longest overdue at the top), then due today, then the next few days, then later, then undated.
 */
public final class MyWorkRules {
    private MyWorkRules() {}

    public enum Kind { TASK, SNAG, RFI, ISSUE, ACTION }
    public enum Bucket { OVERDUE, TODAY, SOON, LATER, NO_DATE }

    /** Within this many days (after today) a job counts as "soon". */
    public static final int SOON_DAYS = 7;

    public record Item(Kind kind, UUID id, UUID projectId, String projectName, String ref, String title,
                       String status, LocalDate dueDate, Bucket bucket) {}

    public static Bucket bucket(LocalDate due, LocalDate today) {
        if (due == null) return Bucket.NO_DATE;
        if (due.isBefore(today)) return Bucket.OVERDUE;
        if (due.isEqual(today)) return Bucket.TODAY;
        return due.isAfter(today.plusDays(SOON_DAYS)) ? Bucket.LATER : Bucket.SOON;
    }

    public static Item item(Kind kind, UUID id, UUID projectId, String projectName, String ref, String title,
                            String status, LocalDate due, LocalDate today) {
        return new Item(kind, id, projectId, projectName, ref, title, status, due, bucket(due, today));
    }

    /** Most urgent first; ties by project then reference so the order is stable between refreshes. */
    public static List<Item> sorted(List<Item> items) {
        return items.stream().sorted(Comparator
                .comparing((Item i) -> i.bucket().ordinal())
                .thenComparing(Item::dueDate, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(i -> i.projectName() == null ? "" : i.projectName())
                .thenComparing(i -> i.ref() == null ? "" : i.ref())).toList();
    }

    public static long count(List<Item> items, Bucket b) {
        return items.stream().filter(i -> i.bucket() == b).count();
    }
}
