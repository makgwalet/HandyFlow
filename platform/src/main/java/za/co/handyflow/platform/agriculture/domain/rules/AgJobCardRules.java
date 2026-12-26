package za.co.handyflow.platform.agriculture.domain.rules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Job cards: a piece of farm work given to a worker, handed in, and approved by a supervisor. Pure rules, no database, so they are
 * tested without Spring. Illegal moves throw IllegalStateException (answered 409), bad input IllegalArgumentException (answered 400).
 * See docs/agriculture/AGRICULTURE-JOB-CARDS-2026-12-26.md.
 *
 * <pre>
 *   OPEN ──assign──▶ ASSIGNED ──start──▶ IN_PROGRESS ──hand in──▶ SUBMITTED ──approve──▶ APPROVED (locked)
 *                                            ▲                        │
 *                                            └──────── send back ─────┘
 *   OPEN, ASSIGNED, IN_PROGRESS and SUBMITTED can be cancelled (with a reason). APPROVED and CANCELLED never change again.
 * </pre>
 */
public final class AgJobCardRules {

    private AgJobCardRules() {}

    public static final String OPEN = "OPEN";
    public static final String ASSIGNED = "ASSIGNED";
    public static final String IN_PROGRESS = "IN_PROGRESS";
    public static final String SUBMITTED = "SUBMITTED";
    public static final String APPROVED = "APPROVED";
    public static final String CANCELLED = "CANCELLED";

    public static final Set<String> STATUSES = Set.of(OPEN, ASSIGNED, IN_PROGRESS, SUBMITTED, APPROVED, CANCELLED);
    public static final Set<String> PRIORITIES = Set.of("LOW", "NORMAL", "HIGH");
    public static final Set<String> TASK_TYPES = Set.of("GENERAL", "FEEDING", "SPRAYING", "IRRIGATION", "PLANTING", "HARVEST",
            "FENCING", "MAINTENANCE", "CLEANING", "OTHER");

    public static final int MAX_TITLE = 200;
    public static final int MAX_ITEM_TEXT = 300;
    public static final int MAX_NOTE = 500;
    public static final int MAX_INSTRUCTIONS = 2000;
    public static final int MAX_ITEMS = 50;
    public static final BigDecimal MAX_HOURS = new BigDecimal("24");

    /** What a person can ask a card to do. */
    public enum Action { EDIT, ASSIGN, START, SUBMIT, APPROVE, SEND_BACK, CANCEL, ADD_ITEM, TICK_ITEM, ADD_TIME, REMOVE_TIME, ADD_PHOTO }

    /** The cards a person may still change: not yet handed in, approved or cancelled. */
    private static boolean working(String s) { return ASSIGNED.equals(s) || IN_PROGRESS.equals(s); }

    private static boolean live(String s) { return OPEN.equals(s) || working(s) || SUBMITTED.equals(s); }

    /** Throws unless {@code action} is allowed on a card in {@code status}. */
    public static void require(String status, Action action) {
        boolean ok = switch (action) {
            case EDIT -> OPEN.equals(status) || working(status);
            case ASSIGN -> OPEN.equals(status) || working(status);
            case START -> ASSIGNED.equals(status);
            case SUBMIT -> working(status);
            case APPROVE, SEND_BACK -> SUBMITTED.equals(status);
            case CANCEL -> live(status);
            case ADD_ITEM -> OPEN.equals(status) || working(status);
            case TICK_ITEM, ADD_TIME, REMOVE_TIME -> working(status);
            case ADD_PHOTO -> OPEN.equals(status) || working(status) || SUBMITTED.equals(status);
        };
        if (!ok) throw new IllegalStateException("A job card that is " + word(status) + " cannot be changed this way");
    }

    /** The status after a person starts, hands in, approves or sends back a card. */
    public static String after(Action action) {
        return switch (action) {
            case ASSIGN -> ASSIGNED;
            case START -> IN_PROGRESS;
            case SUBMIT -> SUBMITTED;
            case APPROVE -> APPROVED;
            case SEND_BACK -> IN_PROGRESS;
            case CANCEL -> CANCELLED;
            default -> throw new IllegalArgumentException(action + " does not change the status");
        };
    }

    private static String word(String status) { return status == null ? "unknown" : status.toLowerCase(Locale.ROOT).replace('_', ' '); }

    /** A supervisor sees every card; anyone else sees only the cards given to them. */
    public static boolean mayView(boolean manager, UUID caller, UUID assignedTo) {
        return manager || (caller != null && caller.equals(assignedTo));
    }

    /**
     * Who may work a card (start, tick, add hours or photos, hand in): the person it is given to. A supervisor may also do these for
     * the worker, for example when the worker has no signal and phones it in.
     */
    public static boolean mayWork(boolean manager, UUID caller, UUID assignedTo) {
        return mayView(manager, caller, assignedTo);
    }

    public static String title(String title) {
        String t = title == null ? "" : title.strip();
        if (t.isEmpty()) throw new IllegalArgumentException("A job card needs a title");
        if (t.length() > MAX_TITLE) throw new IllegalArgumentException("The title can be at most " + MAX_TITLE + " characters");
        return t;
    }

    public static String taskType(String type) {
        String t = type == null || type.isBlank() ? "GENERAL" : type.strip().toUpperCase(Locale.ROOT);
        if (!TASK_TYPES.contains(t)) throw new IllegalArgumentException("Unknown job type " + type);
        return t;
    }

    public static String priority(String priority) {
        String p = priority == null || priority.isBlank() ? "NORMAL" : priority.strip().toUpperCase(Locale.ROOT);
        if (!PRIORITIES.contains(p)) throw new IllegalArgumentException("Unknown priority " + priority);
        return p;
    }

    /** "" means every status; anything else must be a real status. */
    public static String statusFilter(String status) {
        String s = status == null ? "" : status.strip().toUpperCase(Locale.ROOT);
        if (!s.isEmpty() && !STATUSES.contains(s)) throw new IllegalArgumentException("Unknown status " + status);
        return s;
    }

    public static String itemText(String text) {
        String t = text == null ? "" : text.strip();
        if (t.isEmpty()) throw new IllegalArgumentException("A checklist step needs some text");
        if (t.length() > MAX_ITEM_TEXT) throw new IllegalArgumentException("A checklist step can be at most " + MAX_ITEM_TEXT + " characters");
        return t;
    }

    public static void requireRoomForItem(int existing) {
        if (existing >= MAX_ITEMS) throw new IllegalArgumentException("A job card can have at most " + MAX_ITEMS + " checklist steps");
    }

    /** A reason or note: required for send back and cancel, optional (null when blank) for a completion note. */
    public static String note(String note, boolean required, String what) {
        String n = note == null ? "" : note.strip();
        if (n.isEmpty()) {
            if (required) throw new IllegalArgumentException("Please give " + what);
            return null;
        }
        if (n.length() > MAX_NOTE) throw new IllegalArgumentException(capital(what) + " can be at most " + MAX_NOTE + " characters");
        return n;
    }

    /** What the job is: optional, null when blank. */
    public static String instructions(String text) {
        String t = text == null ? "" : text.strip();
        if (t.isEmpty()) return null;
        if (t.length() > MAX_INSTRUCTIONS) throw new IllegalArgumentException("The instructions can be at most " + MAX_INSTRUCTIONS + " characters");
        return t;
    }

    private static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    /** Hours worked in one entry: more than nothing, at most a day, kept to two decimals. */
    public static BigDecimal hours(BigDecimal hours) {
        if (hours == null) throw new IllegalArgumentException("Hours are required");
        BigDecimal h = hours.setScale(2, java.math.RoundingMode.HALF_UP);
        if (h.signum() <= 0) throw new IllegalArgumentException("Hours must be more than zero");
        if (h.compareTo(MAX_HOURS) > 0) throw new IllegalArgumentException("One entry cannot be more than " + MAX_HOURS + " hours");
        return h;
    }

    /** The day the work was done: not in the future, and not before the card was created. */
    public static void requireWorkDate(LocalDate workDate, LocalDate today, LocalDate createdOn) {
        if (workDate == null) throw new IllegalArgumentException("The day worked is required");
        if (workDate.isAfter(today)) throw new IllegalArgumentException("The day worked cannot be in the future");
        if (createdOn != null && workDate.isBefore(createdOn)) throw new IllegalArgumentException("The day worked cannot be before the card was created");
    }
}
