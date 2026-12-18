package za.co.handyflow.platform.tasks.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Objects;

/** The wording of the task history lines for time entries, and who may change a time entry. Nothing here touches the database. */
public final class TasksActivityRules {

    public static final String TIME_LOGGED = "TIME_LOGGED";
    public static final String TIME_EDITED = "TIME_EDITED";
    public static final String TIME_DELETED = "TIME_DELETED";
    public static final String TASK_CREATED = "TASK_CREATED";
    public static final String TASK_MOVED = "TASK_MOVED";
    public static final String TASK_ASSIGNED = "TASK_ASSIGNED";
    public static final String TASK_UNASSIGNED = "TASK_UNASSIGNED";
    public static final String TASK_COMPLETED = "TASK_COMPLETED";
    public static final String DUE_DATE_CHANGED = "DUE_DATE_CHANGED";
    public static final String PRIORITY_CHANGED = "PRIORITY_CHANGED";
    public static final String LINK_CHANGED = "LINK_CHANGED";
    public static final String COMMENT_ADDED = "COMMENT_ADDED";
    public static final String NEXT_COPY_CREATED = "NEXT_COPY_CREATED";
    private static final int NOTE_MAX = 80;
    private static final int DETAIL_MAX = 600;

    private TasksActivityRules() {}

    /** A manager may change any entry; anyone else only the ones they logged themselves. */
    public static boolean mayChangeTimeEntry(boolean canManage, java.util.UUID userId, java.util.UUID entryUserId) {
        if (canManage) return true;
        return userId != null && userId.equals(entryUserId);
    }

    public static String timeLogged(BigDecimal hours, LocalDate date, String note) {
        return clip(hours(hours) + " on " + date + noteText(note));
    }

    /** Lists only what changed; "no change" when nothing did. */
    public static String timeEdited(BigDecimal oldHours, BigDecimal newHours, LocalDate oldDate, LocalDate newDate,
                                    String oldNote, String newNote, String whose) {
        StringBuilder sb = new StringBuilder();
        if (oldHours.compareTo(newHours) != 0) sb.append("hours ").append(hours(oldHours)).append(" to ").append(hours(newHours)).append("; ");
        if (!Objects.equals(oldDate, newDate)) sb.append("date ").append(oldDate).append(" to ").append(newDate).append("; ");
        if (!Objects.equals(blank(oldNote), blank(newNote))) sb.append("note changed; ");
        String changes = sb.length() == 0 ? "no change" : sb.substring(0, sb.length() - 2);
        return clip("Entry by " + whose + ": " + changes);
    }

    /** Keeps what was deleted, so the history still shows it. */
    public static String timeDeleted(BigDecimal hours, LocalDate date, String note, String whose) {
        return clip("Entry by " + whose + ": " + hours(hours) + " on " + date + noteText(note));
    }

    public static String created(String title) { return clip(title == null ? "" : title); }

    public static String moved(String from, String to) { return clip((from == null ? "?" : from) + " to " + (to == null ? "?" : to)); }

    /** The history line on a finished repeating task: when its next copy is due. */
    public static String nextCopy(LocalDate due) { return clip("due " + due); }

    public static String assigned(String name) { return clip(name == null ? "someone" : name); }

    public static String unassigned(String previousName) { return clip(previousName == null ? "" : "was " + previousName); }

    public static String dueChanged(LocalDate oldDate, LocalDate newDate) {
        return (oldDate == null ? "none" : oldDate.toString()) + " to " + (newDate == null ? "none" : newDate.toString());
    }

    public static String priorityChanged(String oldPriority, String newPriority) {
        return clip((oldPriority == null ? "none" : oldPriority) + " to " + (newPriority == null ? "none" : newPriority));
    }

    public static String linkChanged(String oldType, String newType) {
        return clip((oldType == null ? "none" : oldType) + " to " + (newType == null ? "none" : newType));
    }

    private static String hours(BigDecimal h) { return h.stripTrailingZeros().toPlainString() + "h"; }

    private static String noteText(String note) {
        String n = blank(note);
        if (n == null) return "";
        n = n.replaceAll("\\s+", " ");
        return " (" + (n.length() > NOTE_MAX ? n.substring(0, NOTE_MAX) + "..." : n) + ")";
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.strip(); }

    private static String clip(String s) { return s.length() > DETAIL_MAX ? s.substring(0, DETAIL_MAX) : s; }
}
