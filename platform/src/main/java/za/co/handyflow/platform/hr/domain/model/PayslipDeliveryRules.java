package za.co.handyflow.platform.hr.domain.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Who a payslip e-mail goes to, who is skipped and why, and what the message says. Pure. The message carries no pay figures: the payslip is the
 * attachment. Sending is for finalised runs only and is off until a payroll configurer turns it on.
 */
public final class PayslipDeliveryRules {

    private PayslipDeliveryRules() {}

    /** A run is sent in batches of at most this many e-mails, so one request does not run for minutes. Press the button again for the rest. */
    public static final int BATCH = 100;
    /** A pack of more payslips than this is refused: it is built in memory. */
    public static final int PACK_LIMIT = 500;

    public static boolean validAddress(String email) {
        if (email == null) return false;
        String e = email.trim();
        return e.length() <= 254 && e.matches("[^@\\s,;<>\"]+@[^@\\s,;<>\"]+\\.[^@\\s,;<>\"]+");
    }

    /** {@code j***@example.co.za}: enough to recognise, not enough to copy. */
    public static String masked(String email) {
        if (!validAddress(email)) return "";
        String e = email.trim();
        int at = e.indexOf('@');
        return e.charAt(0) + "***" + e.substring(at);
    }

    public record Candidate(UUID payslipId, UUID employeeId, String email, LocalDate alreadySent) {}

    public record Decision(UUID payslipId, UUID employeeId, String to, String skipReason) {
        public boolean send() { return skipReason == null; }
    }

    /** One decision per candidate, in order. Someone already sent to is skipped unless a resend is asked for. */
    public static List<Decision> plan(List<Candidate> people, boolean resend) {
        List<Decision> out = new ArrayList<>();
        for (Candidate c : people) {
            if (c.email() == null || c.email().isBlank()) out.add(new Decision(c.payslipId(), c.employeeId(), null, "No e-mail address on record."));
            else if (!validAddress(c.email())) out.add(new Decision(c.payslipId(), c.employeeId(), null, "The e-mail address on record is not valid."));
            else if (c.alreadySent() != null && !resend) out.add(new Decision(c.payslipId(), c.employeeId(), null, "Already sent on " + c.alreadySent() + "."));
            else out.add(new Decision(c.payslipId(), c.employeeId(), c.email().trim(), null));
        }
        return out;
    }

    public static String subject(String employer, String runNumber) {
        return "Your payslip " + safe(runNumber, 40) + (employer == null || employer.isBlank() ? "" : " from " + safe(employer, 80));
    }

    public static String html(String employer, String firstName, String runNumber, LocalDate periodEnd) {
        return "<p>Hello " + esc(firstName == null || firstName.isBlank() ? "" : safe(firstName, 60)) + ",</p>"
                + "<p>Your payslip for " + (periodEnd == null ? "this period" : "the period ending " + periodEnd) + " (" + esc(safe(runNumber, 40)) + ") is attached.</p>"
                + "<p>It shows your pay and personal details. Keep it safe and do not forward it. If anything on it looks wrong, speak to "
                + esc(employer == null || employer.isBlank() ? "your employer" : safe(employer, 80)) + ".</p>";
    }

    public static String attachmentName(String employeeNumber, String runNumber) {
        return "Payslip " + safe(employeeNumber, 30) + " " + safe(runNumber, 40) + ".pdf";
    }

    /** A name inside a pack: unique per payslip and safe as a path. */
    public static String packEntry(String employeeNumber, String lastName, String runNumber) {
        return safe(runNumber, 40) + "/" + safe(employeeNumber, 30) + " " + safe(lastName, 60) + ".pdf";
    }

    /** Letters, digits, spaces and a few marks only: nothing that can move a file out of its folder or break a header or a line. */
    static String safe(String v, int max) {
        if (v == null) return "";
        String s = v.replaceAll("[^A-Za-z0-9 ._-]", "_").trim();
        s = s.replace("..", "_");
        return s.length() > max ? s.substring(0, max) : s;
    }

    static String esc(String v) { return v.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;"); }

    public static String reasonProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Give a reason for the change, so it can be explained later." : null;
    }

    public static String failureDetail(Exception e) {
        // Never the address or the server's message: only that it failed and the kind of failure.
        return "The e-mail could not be sent (" + e.getClass().getSimpleName() + ").";
    }
}
