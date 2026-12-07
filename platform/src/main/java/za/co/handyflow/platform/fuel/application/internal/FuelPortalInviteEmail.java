package za.co.handyflow.platform.fuel.application.internal;

import za.co.handyflow.platform.shared.email.CustomerEmail.Button;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;

import java.util.List;

/**
 * The email a fuel supplier's customer gets when invited to the fuel customer portal. It used to be the accountant-portal template
 * ("Fuel has invited you to their client portal ... fee notes and compliance status"). This one names the supplier, says what the
 * portal does for a fuel customer, and is sent through the company-branded mailer.
 */
final class FuelPortalInviteEmail {
    private FuelPortalInviteEmail() {}

    static String subject(String supplierName) {
        return clean(supplierName, "Your fuel supplier") + ": your fuel customer portal";
    }

    static Content content(String supplierName, String customerName, String acceptUrl) {
        String supplier = clean(supplierName, "Your fuel supplier");
        String who = clean(customerName, null);
        return new Content(
                supplier + " has invited you to its fuel customer portal.",
                "Your fuel customer portal",
                who == null ? "Hello," : "Hello " + who + ",",
                List.of(supplier + " has set up online access for you. In the portal you can see your orders and deliveries, and request a new order.",
                        "Choose a password to finish setting up your access."),
                List.of(), null,
                new Button("Set up your access", acceptUrl),
                "This link works once and expires in 7 days. If you were not expecting this invitation, you can ignore this email and no access will be created.");
    }

    private static String clean(String s, String fallback) {
        return s == null || s.isBlank() ? fallback : s.trim();
    }
}
