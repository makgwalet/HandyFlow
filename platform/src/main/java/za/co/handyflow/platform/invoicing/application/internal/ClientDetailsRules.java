package za.co.handyflow.platform.invoicing.application.internal;

/** Checks a walk-in customer's address and VAT number before they are saved on an invoice. Pure. */
public final class ClientDetailsRules {

    public static final int MAX_ADDRESS = 500;

    private ClientDetailsRules() {}

    /** Null when both are fine. A blank value is fine (it clears the field). */
    public static String problem(String address, String vatNumber) {
        if (address != null && address.trim().length() > MAX_ADDRESS)
            return "The address can be at most " + MAX_ADDRESS + " characters";
        if (vatNumber != null && !vatNumber.isBlank() && !TaxDocumentRules.looksLikeVatNumber(vatNumber))
            return "A VAT number has 10 digits and starts with 4";
        return null;
    }
}
