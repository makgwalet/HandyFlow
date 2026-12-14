package za.co.handyflow.platform.contracting.application.internal;

import za.co.handyflow.platform.shared.email.CustomerEmail.Button;
import za.co.handyflow.platform.shared.email.CustomerEmail.Callout;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;
import za.co.handyflow.platform.shared.email.CustomerEmail.Fact;
import za.co.handyflow.platform.shared.email.CustomerEmail.Tone;

import java.util.ArrayList;
import java.util.List;

/**
 * What each contracting email says. Plain text only: the layout (company name, colour, logo, signature, escaping of every word)
 * comes from {@code CustomerEmail}, so a title or a reason typed by a person can never become markup. The emails say nothing about
 * what the law makes of an electronic signature; that wording needs the company's attorney.
 */
public final class ContractEmails {
    private ContractEmails() {}

    private static final String AUDIT_NOTE = "When you sign, your IP address, device details and the time are recorded in the contract's audit trail.";

    private static String hello(String name) {
        return name == null || name.isBlank() ? "Hello," : "Dear " + name.trim() + ",";
    }

    private static List<Fact> contractFacts(String title, String number, String type) {
        List<Fact> f = new ArrayList<>();
        f.add(new Fact("Contract", nz(title)));
        if (number != null && !number.isBlank()) f.add(new Fact("Number", number));
        if (type != null && !type.isBlank()) f.add(new Fact("Type", type));
        return f;
    }

    private static String nz(String s) { return s == null ? "" : s; }

    /** The first signing request, or its reminder. */
    static Content signingInvitation(String name, String title, String number, String type, String url, boolean reminder) {
        return new Content(
                (reminder ? "Reminder: " : "") + "Please review and sign " + nz(title),
                reminder ? "A reminder to sign" : "Please review and sign",
                hello(name),
                List.of("You have been asked to review and sign the contract below. The link opens in your browser. You do not need an account.",
                        AUDIT_NOTE),
                contractFacts(title, number, type),
                new Callout(Tone.INFO, "The link works for 72 hours. If it has run out, ask the sender for a new one."),
                new Button("Review and sign", url),
                "If the button does not work, copy this link into your browser: " + nz(url));
    }

    static Content turnToSign(String name, String title, String number, String url) {
        return new Content(
                "It is your turn to sign " + nz(title),
                "It is your turn to sign",
                hello(name),
                List.of("The party before you has signed. Please review and sign the contract below.", AUDIT_NOTE),
                contractFacts(title, number, null),
                new Callout(Tone.INFO, "The link works for 72 hours."),
                new Button("Review and sign", url),
                "If the button does not work, copy this link into your browser: " + nz(url));
    }

    /** Sent to a signer when the sender withdraws the request, or when another signer declined and the contract is closed. */
    static Content withdrawn(String name, String title, String number, String reason, String when) {
        List<Fact> facts = contractFacts(title, number, null);
        if (when != null && !when.isBlank()) facts.add(new Fact("Closed on", when));
        return new Content(
                "The request to sign " + nz(title) + " was closed",
                "The signing request was closed",
                hello(name),
                List.of("Your signing link no longer works and nothing more is needed from you.",
                        "If the sender issues a revised version you will get a new signing link. A signature you already gave on this version stays on record, "
                                + "but this version is not treated as signed by everyone."),
                facts,
                reason == null || reason.isBlank() ? null : new Callout(Tone.WARN, "Reason: " + reason.trim()),
                null, null);
    }

    /** To the organisation's own people. The decline reason is for them, not for the other signers. */
    static Content declined(String name, String partyName, String title, String number, String reason, String url) {
        return new Content(
                nz(partyName) + " declined to sign " + nz(title),
                "A signer declined",
                hello(name),
                List.of(nz(partyName) + " has declined to sign this contract, so it is closed. You can contact them, change the contract and "
                        + "make a new version to send for signing."),
                contractFacts(title, number, null),
                new Callout(Tone.URGENT, reason == null || reason.isBlank() ? "No reason was given." : "Reason given: " + reason.trim()),
                new Button("Open contracts", url == null ? null : url + "/contracts"), null);
    }

    static Content amendmentRequested(String name, String partyName, String title, String number, String clause, String comment, String url) {
        List<Fact> facts = contractFacts(title, number, null);
        if (clause != null && !clause.isBlank()) facts.add(new Fact("Clause", clause.trim()));
        return new Content(
                nz(partyName) + " asked for a change to " + nz(title),
                "A change was requested",
                hello(name),
                List.of(nz(partyName) + " asked for a change before signing. Update the contract and send it again, or reply in the comments."),
                facts,
                new Callout(Tone.WARN, nz(comment)),
                new Button("Open contracts", url == null ? null : url + "/contracts"), null);
    }

    /** Fully signed. The signed copy is attached to the email by the sender code when it could be made. */
    static Content executed(String name, String title, String number, String signedAt, boolean attached, String url, boolean internal) {
        List<Fact> facts = contractFacts(title, number, null);
        facts.add(new Fact("Fully signed on", nz(signedAt)));
        return new Content(
                nz(title) + " has been signed by everyone",
                "The contract is signed",
                hello(name),
                List.of(attached ? "Everyone has signed. The signed copy is attached for your records."
                                 : "Everyone has signed. The signed copy could not be attached to this email; ask the sender for it."),
                facts,
                new Callout(Tone.OK, "All signatures are collected."),
                internal ? new Button("Open contracts", url == null ? null : url + "/contracts") : null, null);
    }

    static Content terminated(String name, String title, String number, String reason, String when, boolean attached, String url, boolean internal) {
        List<Fact> facts = contractFacts(title, number, null);
        facts.add(new Fact("Ended on", nz(when)));
        return new Content(
                nz(title) + " has been terminated",
                "The contract was terminated",
                hello(name),
                List.of(attached ? "The contract has ended early. A copy with its signing history is attached for your records."
                                 : "The contract has ended early."),
                facts,
                new Callout(Tone.URGENT, reason == null || reason.isBlank() ? "No reason was recorded." : "Reason: " + reason.trim()),
                internal ? new Button("Open contracts", url == null ? null : url + "/contracts") : null, null);
    }

    /** The signing code, for a signer with no phone or when the text did not go. */
    static Content otp(String name, String otp, String title) {
        return new Content(
                "Your signing code for " + nz(title),
                "Your signing code",
                hello(name),
                List.of("Use this code to sign " + nz(title) + ". It works for 10 minutes. Do not share it with anyone."),
                List.of(new Fact("Code", nz(otp))),
                null, null, null);
    }

    /** To the organisation's own people, never to the other side. */
    public static Content renewalReminder(String title, String number, int daysLeft, String endDate, boolean autoRenew, String url) {
        List<Fact> facts = contractFacts(title, number, null);
        facts.add(new Fact("Ends on", nz(endDate)));
        facts.add(new Fact("Days left", String.valueOf(daysLeft)));
        return new Content(
                nz(title) + " ends in " + daysLeft + " day" + (daysLeft == 1 ? "" : "s"),
                "A contract is coming to its end",
                "Hello,",
                List.of(autoRenew
                        ? "This contract renews on its own unless a decision is recorded. Decide whether to renew it or end it before the date below."
                        : "This contract expires on the date below. Renew it or let it end."),
                facts,
                new Callout(daysLeft <= 7 ? Tone.URGENT : Tone.WARN, "Open the Renewals screen to record the decision."),
                new Button("Open contracts", url == null ? null : url + "/contracts"), null);
    }
}
