package za.co.handyflow.platform.accountant.application.internal;

import za.co.handyflow.platform.accountant.dto.UpdateClientRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import org.springframework.http.HttpStatus;

import java.time.LocalDate;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Pure rules for editing a client. A null field means "leave as is"; a blank
 * string clears an optional field. Everything is checked before anything is saved.
 */
public final class ClientEditRules {

    public static final Set<String> VAT_CATEGORIES = Set.of("A", "B", "C", "D", "E", "F");
    public static final Set<String> RISK = Set.of("LOW", "MEDIUM", "HIGH");
    private static final Pattern SA_VAT = Pattern.compile("^4\\d{9}$");
    private static final Pattern SA_TAX_REF = Pattern.compile("^\\d{10}$");
    private static final Pattern EMAIL = Pattern.compile("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$");

    private ClientEditRules() {}

    /** Trim; blank becomes null (clear). Null stays null (unchanged) — callers check the original. */
    public static String clean(String v) {
        if (v == null) return null;
        String t = v.trim();
        return t.isEmpty() ? "" : t;
    }

    public static void validate(UpdateClientRequest r) {
        if (r.tradingName() != null && r.tradingName().isBlank())
            fail("Trading name cannot be empty.", "TRADING_NAME_REQUIRED");
        max(r.tradingName(), 200, "Trading name");
        max(r.registeredName(), 200, "Registered name");
        max(r.registrationNumber(), 30, "Registration number");
        max(r.contactEmail(), 200, "Contact email");
        max(r.contactPhone(), 30, "Contact phone");
        max(r.addressStreet(), 200, "Street");
        max(r.addressSuburb(), 100, "Suburb");
        max(r.addressCity(), 100, "City");
        max(r.addressProvince(), 50, "Province");
        max(r.addressPostalCode(), 10, "Postal code");

        String tax = digits(r.taxReferenceNumber());
        if (tax != null && !tax.isEmpty() && !SA_TAX_REF.matcher(tax).matches())
            fail("Tax reference number must be 10 digits.", "TAX_REF_INVALID");
        String vat = digits(r.vatNumber());
        if (vat != null && !vat.isEmpty() && !SA_VAT.matcher(vat).matches())
            fail("VAT number must be 10 digits starting with 4.", "VAT_NUMBER_INVALID");
        if (r.vatCategory() != null && !r.vatCategory().isBlank()
                && !VAT_CATEGORIES.contains(r.vatCategory().trim().toUpperCase()))
            fail("VAT category must be A, B, C, D, E or F.", "VAT_CATEGORY_INVALID");
        if (r.riskRating() != null && !RISK.contains(r.riskRating().trim().toUpperCase()))
            fail("Risk rating must be LOW, MEDIUM or HIGH.", "RISK_INVALID");
        if (r.contactEmail() != null && !r.contactEmail().isBlank()
                && !EMAIL.matcher(r.contactEmail().trim()).matches())
            fail("Contact email is not a valid address.", "EMAIL_INVALID");
    }

    /** VAT number is the one field that must be present when the client has a VAT category. */
    public static void checkVatPair(String vatNumber, String vatCategory) {
        boolean hasCat = vatCategory != null && !vatCategory.isBlank();
        boolean hasNum = vatNumber != null && !vatNumber.isBlank();
        if (hasCat && !hasNum)
            fail("A VAT category needs a VAT number. Add the number or clear the category.", "VAT_NUMBER_REQUIRED");
    }

    public static void validateTcsPin(String pin, LocalDate expiry, LocalDate today) {
        if (pin == null || pin.isBlank()) {
            if (expiry != null) fail("Enter the TCS PIN together with its expiry date.", "TCS_PIN_REQUIRED");
            return;
        }
        if (pin.trim().length() > 20) fail("TCS PIN is too long (20 characters at most).", "TCS_PIN_INVALID");
        if (expiry == null) fail("Enter the TCS PIN expiry date.", "TCS_EXPIRY_REQUIRED");
        if (expiry.isBefore(today)) fail("The TCS PIN expiry date is in the past.", "TCS_EXPIRY_PAST");
    }

    /** Fields that change what the SARS calendar looks like. */
    public static boolean affectsDeadlines(String oldVatCategory, String newVatCategory,
                                           Integer oldYearEnd, Integer newYearEnd) {
        return !java.util.Objects.equals(norm(oldVatCategory), norm(newVatCategory))
                || !java.util.Objects.equals(oldYearEnd, newYearEnd);
    }

    private static String norm(String s) { return s == null || s.isBlank() ? null : s.trim().toUpperCase(); }
    private static String digits(String s) { return s == null ? null : s.replaceAll("[\\s-]", ""); }
    private static void max(String v, int n, String label) {
        if (v != null && v.trim().length() > n) fail(label + " is too long (" + n + " characters at most).", "FIELD_TOO_LONG");
    }
    private static void fail(String msg, String code) {
        throw new HandyFlowException(msg, HttpStatus.BAD_REQUEST, code);
    }
}
