package za.co.handyflow.platform.fleet.application.internal;

import za.co.handyflow.platform.shared.email.CustomerEmail.Callout;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;
import za.co.handyflow.platform.shared.email.CustomerEmail.Fact;
import za.co.handyflow.platform.shared.email.CustomerEmail.Tone;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * The wording of the emails Fleet sends: a driver's licence or PrDP reminder, and a purchase order to a workshop.
 * Pure text; the company branding, sender and queueing are done by the invoicing notice facade. Plain text only (the layout escapes it).
 */
public final class FleetEmails {

    private FleetEmails() {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final Pattern ADDRESS = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    /** A plain shape check; the mail queue does the real deliverability check. */
    public static boolean looksLikeEmail(String s) {
        return s != null && s.length() <= 254 && ADDRESS.matcher(s.trim()).matches();
    }

    // ── driver document reminder ─────────────────────────────────────────────

    public static String driverReminderSubject(String docLabel, long daysUntil) {
        return "Your " + word(docLabel) + " " + ComplianceAlertRules.when(daysUntil);
    }

    public static Content driverReminder(String company, String driverFirstName, String docLabel, LocalDate expiry, long daysUntil) {
        boolean expired = daysUntil <= 0;
        String doc = word(docLabel);
        List<String> paragraphs = new ArrayList<>();
        paragraphs.add("Your " + doc + " " + ComplianceAlertRules.when(daysUntil) + " (" + expiry.format(DAY) + ").");
        paragraphs.add(expired
                ? "You may not drive a company vehicle until it has been renewed. Please renew it as soon as you can and give the new details to the fleet office."
                : "Please renew it in good time and give the new details to the fleet office, so you can keep driving without a break.");
        return new Content(
                "Your " + doc + " " + ComplianceAlertRules.when(daysUntil),
                expired ? docLabel + " expired" : docLabel + " due for renewal",
                greeting(driverFirstName),
                paragraphs,
                List.of(new Fact("Document", docLabel), new Fact("Expiry date", expiry.format(DAY)),
                        new Fact("Status", ComplianceAlertRules.headline(daysUntil))),
                new Callout(expired ? Tone.URGENT : (daysUntil <= 14 ? Tone.WARN : Tone.INFO),
                        expired ? "Not valid for driving." : "Valid for " + daysUntil + (daysUntil == 1 ? " more day." : " more days.")),
                null,
                "This reminder was sent by " + company + " about your driver records.");
    }

    // ── purchase order to a workshop ─────────────────────────────────────────

    public record PurchaseOrderIn(String company, String supplier, String poNumber, String workOrderRef, String registration,
                                  String vehicle, String work, BigDecimal quotedExVat, LocalDate scheduledFor) {}

    public static String purchaseOrderSubject(PurchaseOrderIn in) {
        return "Purchase order " + in.poNumber() + " from " + in.company();
    }

    public static Content purchaseOrder(PurchaseOrderIn in) {
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Purchase order", in.poNumber()));
        if (in.registration() != null && !in.registration().isBlank()) {
            String v = in.vehicle() == null || in.vehicle().isBlank() ? "" : " (" + in.vehicle().trim() + ")";
            facts.add(new Fact("Vehicle", in.registration() + v));
        }
        if (in.work() != null && !in.work().isBlank()) facts.add(new Fact("Work", in.work()));
        if (in.quotedExVat() != null) facts.add(new Fact("Approved amount", money(in.quotedExVat()) + " excl. VAT"));
        if (in.scheduledFor() != null) facts.add(new Fact("Booked for", in.scheduledFor().format(DAY)));
        return new Content(
                "Purchase order " + in.poNumber() + " from " + in.company(),
                "Purchase order " + in.poNumber(),
                greeting(in.supplier()),
                List.of("Please find our purchase order attached. Quote " + in.poNumber() + " on your invoice.",
                        "If the cost is going to be more than the approved amount, please tell us before you do the work, so we can approve the new amount."),
                facts, null, null,
                "Work order reference: " + in.workOrderRef() + ".");
    }

    // ── a fine nominated to a driver ─────────────────────────────────────────

    public record FineNoticeIn(String company, String driverFirstName, String noticeNumber, String registration, String offence, java.time.Instant offenceAt,
                               String location, BigDecimal penalty, LocalDate respondBy, boolean recoverFromDriver) {}

    public static String fineNoticeSubject(FineNoticeIn in) {
        return "Traffic fine " + in.noticeNumber() + " for " + in.registration();
    }

    public static Content fineNotice(FineNoticeIn in) {
        String when = in.offenceAt().atZone(java.time.ZoneId.of("Africa/Johannesburg")).format(DateTimeFormatter.ofPattern("d MMM yyyy 'at' HH:mm", Locale.ENGLISH));
        List<Fact> facts = new ArrayList<>();
        facts.add(new Fact("Notice number", in.noticeNumber()));
        facts.add(new Fact("Vehicle", in.registration()));
        facts.add(new Fact("Offence", in.offence()));
        facts.add(new Fact("When", when));
        if (in.location() != null && !in.location().isBlank()) facts.add(new Fact("Where", in.location()));
        facts.add(new Fact("Fine", money(in.penalty())));
        if (in.respondBy() != null) facts.add(new Fact("Respond by", in.respondBy().format(DAY)));
        List<String> paragraphs = new ArrayList<>();
        paragraphs.add("A traffic fine was issued for " + in.registration() + " at the time you were driving it. " + in.company()
                + " has named you as the driver on the notice.");
        paragraphs.add("The notice now comes to you. Please deal with it before the date below; paying early may carry a discount.");
        if (in.recoverFromDriver()) paragraphs.add("If " + in.company() + " pays this fine for you, the amount can be recovered from you. Speak to the fleet office about how.");
        return new Content(
                "Traffic fine " + in.noticeNumber() + " for " + in.registration(),
                "A traffic fine has been nominated to you",
                greeting(in.driverFirstName()),
                paragraphs, facts,
                in.respondBy() == null ? null : new Callout(Tone.WARN, "Act before " + in.respondBy().format(DAY) + "."),
                null,
                "This message was sent by " + in.company() + " about a traffic fine on a company vehicle.");
    }

    /** "Driving licence" reads as "driving licence" in a sentence; the acronym PrDP stays as it is. */
    private static String word(String docLabel) {
        return docLabel.equals("PrDP") ? docLabel : docLabel.toLowerCase(Locale.ENGLISH);
    }

    static String greeting(String name) {
        return name == null || name.isBlank() ? "Hello," : "Hello " + name.trim() + ",";
    }

    static String money(BigDecimal v) {
        return "R " + String.format(Locale.ENGLISH, "%,.2f", v.setScale(2, RoundingMode.HALF_UP)).replace(',', ' ');
    }
}
