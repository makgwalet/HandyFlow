package za.co.handyflow.platform.bookingagency.domain.model;

import java.util.ArrayList;
import java.util.List;

/**
 * The client rulebook: what agents say and do for one client. Pure.
 * A version moves DRAFT -> SENT (to the client) -> APPROVED, or SENT -> CHANGES_ASKED -> (edit) -> SENT again. A newly approved version
 * makes the one before it SUPERSEDED. Only a draft or a version the client sent back can be edited; a sent one must be withdrawn first.
 */
public final class RulebookRules {

    private RulebookRules() {}

    public static final String DRAFT = "DRAFT";
    public static final String SENT = "SENT";
    public static final String CHANGES_ASKED = "CHANGES_ASKED";
    public static final String APPROVED = "APPROVED";
    public static final String SUPERSEDED = "SUPERSEDED";

    public static final int MAX_GREETING = 600;
    public static final int MAX_CLOSING = 600;
    public static final int MAX_RULES = 3000;
    public static final int MAX_FAQS = 30;
    public static final int MAX_CONTACTS = 10;
    public static final int MAX_QUESTION = 200;
    public static final int MAX_ANSWER = 1000;
    public static final int MAX_NOTE = 1000;

    public record Faq(String question, String answer) {}

    public record Contact(String name, String role, String phone, String email, String when) {}

    public record Content(String greeting, String closing, String bookingRules, List<Faq> faqs, List<Contact> contacts) {}

    public static boolean canEdit(String status) { return DRAFT.equals(status) || CHANGES_ASKED.equals(status); }
    public static boolean canSend(String status) { return canEdit(status); }
    public static boolean canWithdraw(String status) { return SENT.equals(status); }
    public static boolean canDecide(String status) { return SENT.equals(status); }
    /** Staff may record that the client agreed outside the portal while the version is still open. */
    public static boolean canAgree(String status) { return DRAFT.equals(status) || SENT.equals(status) || CHANGES_ASKED.equals(status); }

    /** Trims text, drops completely blank rows, turns missing parts into empty ones. */
    public static Content clean(Content c) {
        List<Faq> faqs = new ArrayList<>();
        if (c.faqs() != null) for (Faq f : c.faqs()) {
            if (f == null) continue;
            String q = t(f.question()), a = t(f.answer());
            if (q.isEmpty() && a.isEmpty()) continue;
            faqs.add(new Faq(q, a));
        }
        List<Contact> contacts = new ArrayList<>();
        if (c.contacts() != null) for (Contact k : c.contacts()) {
            if (k == null) continue;
            Contact n = new Contact(t(k.name()), t(k.role()), t(k.phone()), t(k.email()), t(k.when()));
            if (n.name().isEmpty() && n.role().isEmpty() && n.phone().isEmpty() && n.email().isEmpty() && n.when().isEmpty()) continue;
            contacts.add(n);
        }
        return new Content(t(c.greeting()), t(c.closing()), t(c.bookingRules()), faqs, contacts);
    }

    /** What is wrong with (cleaned) content, in plain words, or null when it can be saved as a draft. */
    public static String problem(Content c) {
        if (c.greeting().length() > MAX_GREETING) return "The greeting is too long (most " + MAX_GREETING + " characters).";
        if (c.closing().length() > MAX_CLOSING) return "The closing is too long (most " + MAX_CLOSING + " characters).";
        if (c.bookingRules().length() > MAX_RULES) return "The booking rules are too long (most " + MAX_RULES + " characters).";
        if (c.faqs().size() > MAX_FAQS) return "At most " + MAX_FAQS + " questions and answers.";
        int i = 0;
        for (Faq f : c.faqs()) {
            i++;
            if (f.question().isEmpty() || f.answer().isEmpty()) return "Question " + i + " needs both a question and an answer.";
            if (f.question().length() > MAX_QUESTION) return "Question " + i + " is too long (most " + MAX_QUESTION + " characters).";
            if (f.answer().length() > MAX_ANSWER) return "The answer to question " + i + " is too long (most " + MAX_ANSWER + " characters).";
        }
        if (c.contacts().size() > MAX_CONTACTS) return "At most " + MAX_CONTACTS + " contacts.";
        i = 0;
        for (Contact k : c.contacts()) {
            i++;
            if (k.name().isEmpty()) return "Contact " + i + " needs a name.";
            if (k.phone().isEmpty() && k.email().isEmpty()) return "Contact " + i + " (" + k.name() + ") needs a phone number or an email address.";
            if (k.name().length() > 100 || k.role().length() > 100 || k.when().length() > 200 || k.phone().length() > 50) return "Contact " + i + " has a field that is too long.";
            if (!k.email().isEmpty() && (k.email().length() > 255 || !k.email().matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))) return "The email address of contact " + i + " does not look right.";
        }
        return null;
    }

    /** As {@link #problem} plus what a version needs before the client is asked to approve it. */
    public static String sendProblem(Content c) {
        String p = problem(c);
        if (p != null) return p;
        if (c.greeting().isEmpty()) return "Write the greeting agents use when they answer for this client.";
        return null;
    }

    /** The reason the client gives when asking for changes (required), or the note when staff record an agreement (required, 3+ characters). */
    public static String noteProblem(String note, String missing) {
        if (note == null || note.trim().length() < 3) return missing;
        if (note.trim().length() > MAX_NOTE) return "That note is too long (most " + MAX_NOTE + " characters).";
        return null;
    }

    private static String t(String s) { return s == null ? "" : s.trim(); }
}
