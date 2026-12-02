package za.co.handyflow.platform.desk.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * Pure rules for Desk automation: which events can start a rule, how a rule's conditions are matched against a ticket,
 * and what a valid rule looks like. A rule runs when its event happens, if every condition it sets matches.
 */
public final class DeskAutomationRules {

    private DeskAutomationRules() {}

    public static final String TICKET_CREATED = "TICKET_CREATED", CUSTOMER_REPLIED = "CUSTOMER_REPLIED", STATUS_CHANGED = "STATUS_CHANGED";
    public static final Set<String> TRIGGERS = Set.of(TICKET_CREATED, CUSTOMER_REPLIED, STATUS_CHANGED);

    public static final String ASSIGN_USER = "ASSIGN_USER", ASSIGN_TEAM = "ASSIGN_TEAM", SET_CATEGORY = "SET_CATEGORY",
            SET_PRIORITY = "SET_PRIORITY", ADD_NOTE = "ADD_NOTE";
    public static final Set<String> ACTIONS = Set.of(ASSIGN_USER, ASSIGN_TEAM, SET_CATEGORY, SET_PRIORITY, ADD_NOTE);

    public static final Set<String> PRIORITIES = Set.of("LOW", "NORMAL", "HIGH", "URGENT");
    public static final Set<String> CHANNELS = Set.of("INTERNAL", "HELPDESK");
    public static final Set<String> STATUSES = Set.of("OPEN", "IN_PROGRESS", "WAITING_ON_CUSTOMER", "WAITING_ON_THIRD_PARTY", "RESOLVED", "CLOSED");

    public static final int MAX_RULES = 50, MAX_ACTIONS = 5, MAX_NAME = 100, MAX_TEXT = 100, MAX_NOTE = 2000;

    /** What a rule asks about a ticket. Blank or null means "any". */
    public record Conditions(String channel, String ticketType, String priority, UUID categoryId, String textContains, String newStatus) {}

    /** One thing a rule does. Only the field that belongs to its type is used. */
    public record Action(String type, UUID userId, UUID teamId, UUID categoryId, String priority, String text) {}

    /** The facts about a ticket that rules look at. */
    public record TicketFacts(String channel, String ticketType, String priority, UUID categoryId, String subject, String description,
                              String status, boolean restricted) {}

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static String up(String s) { return s == null ? "" : s.strip().toUpperCase(Locale.ROOT); }

    /** Rules never touch confidential tickets, and a closed ticket cannot be changed. */
    public static boolean mayRunOn(TicketFacts t) {
        return t != null && !t.restricted() && !"CLOSED".equals(t.status());
    }

    /** Do all of the conditions the rule sets match this ticket for this event? */
    public static boolean matches(String trigger, Conditions c, TicketFacts t, String eventStatus) {
        if (!mayRunOn(t)) return false;
        if (!blank(c.channel()) && !up(c.channel()).equals(up(t.channel()))) return false;
        if (!blank(c.ticketType()) && !up(c.ticketType()).equals(up(t.ticketType()))) return false;
        if (!blank(c.priority()) && !up(c.priority()).equals(up(t.priority()))) return false;
        if (c.categoryId() != null && !c.categoryId().equals(t.categoryId())) return false;
        if (STATUS_CHANGED.equals(trigger) && !blank(c.newStatus()) && !up(c.newStatus()).equals(up(eventStatus))) return false;
        if (!blank(c.textContains())) {
            String needle = c.textContains().strip().toLowerCase(Locale.ROOT);
            String hay = ((t.subject() == null ? "" : t.subject()) + "\n" + (t.description() == null ? "" : t.description())).toLowerCase(Locale.ROOT);
            if (!hay.contains(needle)) return false;
        }
        return true;
    }

    /** What is wrong with one action, or null. */
    public static String actionProblem(Action a) {
        if (a == null || !ACTIONS.contains(up(a.type()))) return "Choose what the rule should do.";
        return switch (up(a.type())) {
            case ASSIGN_USER -> a.userId() == null ? "Choose who the ticket is assigned to." : null;
            case ASSIGN_TEAM -> a.teamId() == null ? "Choose which team the ticket goes to." : null;
            case SET_CATEGORY -> a.categoryId() == null ? "Choose the category." : null;
            case SET_PRIORITY -> PRIORITIES.contains(up(a.priority())) ? null : "Choose a priority: low, normal, high or urgent.";
            case ADD_NOTE -> blank(a.text()) ? "Write the note." : a.text().strip().length() > MAX_NOTE ? "The note can be at most " + MAX_NOTE + " characters." : null;
            default -> "Choose what the rule should do.";
        };
    }

    /** What is wrong with a whole rule, or null. */
    public static String ruleProblem(String name, String trigger, Conditions c, List<Action> actions) {
        if (blank(name)) return "Give the rule a name.";
        if (name.strip().length() > MAX_NAME) return "The name can be at most " + MAX_NAME + " characters.";
        if (!TRIGGERS.contains(up(trigger))) return "Choose when the rule runs.";
        if (c != null) {
            if (!blank(c.channel()) && !CHANNELS.contains(up(c.channel()))) return "The channel must be internal or helpdesk.";
            if (!blank(c.priority()) && !PRIORITIES.contains(up(c.priority()))) return "The priority condition must be low, normal, high or urgent.";
            if (!blank(c.newStatus()) && !STATUSES.contains(up(c.newStatus()))) return "Choose a valid status.";
            if (!blank(c.newStatus()) && !STATUS_CHANGED.equals(up(trigger))) return "A status condition only applies when the trigger is a status change.";
            if (!blank(c.textContains()) && c.textContains().strip().length() > MAX_TEXT) return "The text to look for can be at most " + MAX_TEXT + " characters.";
        }
        if (actions == null || actions.isEmpty()) return "A rule needs at least one action.";
        if (actions.size() > MAX_ACTIONS) return "A rule can have at most " + MAX_ACTIONS + " actions.";
        List<String> seen = new ArrayList<>();
        for (Action a : actions) {
            String p = actionProblem(a);
            if (p != null) return p;
            String t = up(a.type());
            if (!ADD_NOTE.equals(t) && seen.contains(t)) return "Each kind of action can only be used once in a rule (except notes).";
            seen.add(t);
        }
        return null;
    }
}
