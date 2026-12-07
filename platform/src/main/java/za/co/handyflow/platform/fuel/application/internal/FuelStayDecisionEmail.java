package za.co.handyflow.platform.fuel.application.internal;

import za.co.handyflow.platform.shared.email.CustomerEmail.Button;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;
import za.co.handyflow.platform.shared.email.CustomerEmail.Fact;

import java.time.LocalDate;
import java.util.List;

/** The email a customer gets when the truck stop confirms or declines an overnight stay request. Sent through the company-branded mailer. */
final class FuelStayDecisionEmail {
    private FuelStayDecisionEmail() {}

    static String subject(boolean approved, String registration) {
        String reg = clean(registration, "your vehicle");
        return approved ? "Overnight stay confirmed for " + reg : "Overnight stay request declined for " + reg;
    }

    static Content content(boolean approved, String supplierName, String registration, LocalDate arrival, LocalDate departure, String decisionNote, String portalUrl) {
        String supplier = clean(supplierName, "The truck stop");
        String reg = clean(registration, "your vehicle");
        String note = clean(decisionNote, null);
        List<Fact> facts = List.of(new Fact("Vehicle", reg), new Fact("Arrival", String.valueOf(arrival)), new Fact("Departure", String.valueOf(departure)));
        String body = approved
                ? supplier + " has booked a bay for " + reg + " for the dates below."
                : supplier + " could not book " + reg + " for the dates you asked for. Please call us if you would like other dates.";
        List<String> paragraphs = note == null ? List.of(body) : List.of(body, "Note from " + supplier + ": " + note);
        return new Content(
                approved ? "Your overnight stay is confirmed." : "Your overnight stay request was declined.",
                approved ? "Your overnight stay is confirmed" : "Your overnight stay request was declined",
                "Hello,", paragraphs, facts, null,
                new Button("Open your portal", portalUrl),
                "You are receiving this because a stay was requested for this vehicle through the fuel customer portal.");
    }

    private static String clean(String s, String fallback) {
        return s == null || s.isBlank() ? fallback : s.trim();
    }
}
