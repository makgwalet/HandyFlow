package za.co.handyflow.platform.projects.application.internal;

import za.co.handyflow.platform.shared.email.CustomerEmail.Button;
import za.co.handyflow.platform.shared.email.CustomerEmail.Callout;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;
import za.co.handyflow.platform.shared.email.CustomerEmail.Fact;
import za.co.handyflow.platform.shared.email.CustomerEmail.Tone;

import java.util.List;

/** What each Projects email says. Plain text only: the shared email layout escapes it. */
public final class ProjectEmails {
    private ProjectEmails() {}

    private static Button open(String frontendUrl, String path, String label) {
        return frontendUrl == null || frontendUrl.isBlank() ? null : new Button(label, frontendUrl.replaceAll("/+$", "") + path);
    }

    public static Content changeOrderApproved(String project, String coNumber, String approvedBy, String url) {
        return new Content(coNumber + " approved on " + project, "Change order approved", null,
                List.of("A change order has been approved on " + project + ". The project budget has been updated."),
                List.of(new Fact("Change order", coNumber), new Fact("Approved by", approvedBy)), null,
                open(url, "/projects", "Review the cost plan"), null);
    }

    public static Content milestoneOverdue(String project, String milestone, String plannedEnd, String url) {
        return new Content("A milestone on " + project + " is overdue", "Milestone overdue", null,
                List.of("A milestone on " + project + " is past its planned date. Update the task status or adjust the schedule."),
                List.of(new Fact("Milestone", milestone), new Fact("Was due", plannedEnd)),
                new Callout(Tone.WARN, "Overdue since " + plannedEnd), open(url, "/projects", "Open the project"), null);
    }

    public static Content riskEscalated(String project, String risk, String rating, String url) {
        Tone tone = "RED".equals(rating) ? Tone.URGENT : Tone.WARN;
        return new Content("A risk on " + project + " is now " + rating, "Risk escalated to " + rating, null,
                List.of("A risk on " + project + " has been rated " + rating + ". Review the register and update the mitigation actions."),
                List.of(new Fact("Risk", risk), new Fact("Rating", rating)),
                new Callout(tone, "Rated " + rating), open(url, "/projects", "Open the risk register"), null);
    }

    /** The weekly safety reminder for one project: each line is one induction or permit that needs attention. */
    public static Content safetyReminder(String project, List<String> lines, String url) {
        return new Content("Safety items need attention on " + project, "Safety reminder", null,
                List.of("These inductions and permits on " + project + " need attention. Renew the inductions and close or cancel the permits."),
                lines.stream().map(l -> new Fact("Item", l)).toList(),
                new Callout(Tone.WARN, lines.size() + " to look at"), open(url, "/projects", "Open the Safety tab"), null);
    }

    /** One email per company listing the client links that run out soon or just ran out. */
    public static Content portalLinksRunningOut(List<String> lines, String url) {
        return new Content("Client links need renewing", "Client portal links", null,
                List.of("These client portal links run out soon or have just run out. A client cannot open an expired link. Open the project, go to Portal access and issue a new link."),
                lines.stream().map(l -> new Fact("Link", l)).toList(),
                new Callout(Tone.WARN, lines.size() + " to renew"), open(url, "/projects", "Open Projects"), null);
    }

    public static Content rfiSubmitted(String project, String number, String title, String url) {
        return new Content(number + " submitted on " + project, "RFI submitted", null,
                List.of("A new request for information has been submitted on " + project + "."),
                List.of(new Fact("RFI", number), new Fact("Title", title)), null, open(url, "/projects", "Review the RFI"), null);
    }

    public static Content rfiResponded(String project, String number, String title, String by, String url) {
        return new Content("A response to " + number + " on " + project, "RFI response received", null,
                List.of("A response has been given for an RFI on " + project + ". Close it if you are satisfied."),
                List.of(new Fact("RFI", number), new Fact("Title", title), new Fact("Responded by", by)), null,
                open(url, "/projects", "Review the response"), null);
    }

    public static Content rfiAssigned(String project, String number, String title, String by, String url) {
        return new Content(number + " needs your answer", "RFI assigned to you", null,
                List.of("You have been asked to respond to an RFI on " + project + "."),
                List.of(new Fact("RFI", number), new Fact("Title", title), new Fact("Assigned by", by)), null,
                open(url, "/projects", "Answer the RFI"), null);
    }

    public static Content rfiClarification(String project, String number, String title, String question, String url) {
        return new Content("More information is needed on " + number, "Clarification requested", null,
                List.of("More information is needed on an RFI you answered on " + project + "."),
                List.of(new Fact("RFI", number), new Fact("Title", title), new Fact("Question", question)), null,
                open(url, "/projects", "Respond"), null);
    }

    public static Content rfiOverdue(String project, String number, String title, String dueDate, int daysOverdue, String url) {
        return new Content(number + " is unanswered", "RFI overdue", null,
                List.of("An RFI on " + project + " is " + daysOverdue + " day(s) past its due date and still unanswered. "
                        + "Unanswered RFIs can hold up site work."),
                List.of(new Fact("RFI", number), new Fact("Title", title), new Fact("Was due", dueDate)),
                new Callout(Tone.URGENT, daysOverdue + " day(s) overdue"), open(url, "/projects", "Respond or escalate"), null);
    }

    public static Content portalInvite(String clientName, String company, String acceptUrl) {
        return new Content(company + " invites you to follow your projects online", "Follow your projects online",
                "Dear " + (clientName == null || clientName.isBlank() ? "client" : clientName.trim()) + ",",
                List.of(company + " has invited you to follow your projects online: progress, milestones, shared documents and change orders."),
                List.of(), null, new Button("Accept the invitation", acceptUrl),
                "If you were not expecting this invitation you can ignore this email.");
    }
}
