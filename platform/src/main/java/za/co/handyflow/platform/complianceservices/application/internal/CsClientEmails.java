package za.co.handyflow.platform.complianceservices.application.internal;

import za.co.handyflow.platform.shared.email.CustomerEmail.Button;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;

import java.util.List;

/**
 * Every email a practice sends to its own clients' portal users. All of them name the practice (never the product), carry one button into the
 * portal, and say nothing about fees or figures. Plain text in, the shared branded layout out: the practice's logo, colour and signature are added
 * when the email is sent.
 */
final class CsClientEmails {
    private CsClientEmails() {}

    private static final String FALLBACK = "Your compliance adviser";

    static String practice(String name) { return name == null || name.isBlank() ? FALLBACK : name.trim(); }

    static String greeting(String person) { return person == null || person.isBlank() ? "Hello," : "Hello " + person.trim() + ","; }

    // ---- invite ----

    static String inviteSubject(String practice) { return practice(practice) + ": your client portal"; }

    static Content invite(String practice, String clientName, String acceptUrl) {
        String p = practice(practice);
        String c = clientName == null || clientName.isBlank() ? "your company" : clientName.trim();
        return new Content(
                p + " has invited you to its client portal for " + c + ".",
                "Your client portal",
                "Hello,",
                List.of(p + " has set up online access for " + c + ". In the portal you can see your compliance status, send documents and questions to the practice, and follow quotes and agreements.",
                        "Choose a password to finish setting up your access. If you already have a portal login, use the same email address and you will be asked to sign in."),
                List.of(), null,
                new Button("Set up your access", acceptUrl),
                "This link works once and expires in 7 days. If you were not expecting this invitation, you can ignore this email and no access will be created.");
    }

    // ---- password reset ----

    static String resetSubject(String practice) { return practice(practice) + ": reset your portal password"; }

    static Content reset(String practice, String person, String resetUrl) {
        String p = practice(practice);
        return new Content(
                "Choose a new password for your " + p + " client portal.",
                "Reset your password",
                greeting(person),
                List.of("We received a request to reset the password for your " + p + " client portal login. Use the button below to choose a new one."),
                List.of(), null,
                new Button("Choose a new password", resetUrl),
                "This link works once and expires in 15 minutes. If you did not ask for this, you can ignore this email and your password stays as it is.");
    }

    // ---- practice replied ----

    static String repliedSubject(String practice) { return practice(practice) + ": a reply to your question"; }

    static Content replied(String practice, String person, String querySubject, String portalUrl) {
        String p = practice(practice);
        return new Content(
                p + " has replied to your question.",
                "You have a reply",
                greeting(person),
                List.of(p + " has replied to your question" + (querySubject == null || querySubject.isBlank() ? "." : ": " + querySubject.trim() + "."),
                        "For your privacy the reply itself is not in this email. Sign in to the portal to read it."),
                List.of(), null,
                new Button("Read the reply", portalUrl), null);
    }

    // ---- tender waiting for approval ----

    static String tenderSubject(String practice) { return practice(practice) + ": a tender needs your approval"; }

    static Content tender(String practice, String person, String tenderNumber, String tenderName, String portalUrl) {
        String p = practice(practice);
        String what = (tenderNumber == null ? "" : tenderNumber.trim() + " ") + (tenderName == null ? "" : tenderName.trim());
        return new Content(
                p + " is waiting for your approval of a tender.",
                "A tender needs your approval",
                greeting(person),
                List.of(p + " has prepared a tender for you" + (what.isBlank() ? "." : ": " + what.trim() + "."),
                        "Please sign in to the portal to review it and approve or send it back. The practice cannot submit it until you have approved."),
                List.of(), null,
                new Button("Review the tender", portalUrl), null);
    }
}
