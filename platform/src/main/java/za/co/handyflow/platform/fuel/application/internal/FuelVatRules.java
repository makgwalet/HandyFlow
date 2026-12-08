package za.co.handyflow.platform.fuel.application.internal;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * VAT treatment of a fuel product on a customer invoice (Fuel audit P0-2). Plain rules, no Spring.
 *
 * Before this, every fuel line was charged the tenant's standard rate, so every diesel and petrol invoice
 * overcharged the customer 15% and overstated output VAT.
 *
 *  - Petrol and diesel ("fuel levy goods"): zero-rated, VAT Act s11(1)(h).
 *  - Illuminating paraffin that is marked: zero-rated, s11(1)(l). The invoice line must say it is marked.
 *  - Illuminating paraffin that is NOT marked (fuel type PARAFFIN_UNMARKED): standard rate. Plain PARAFFIN stays marked, so existing data is unchanged.
 *  - Everything else (LPG/gas, lubricants, AdBlue, jet fuel, "OTHER", services): standard rate.
 *
 * Unknown product names fall back to STANDARD on purpose: charging VAT that should not be charged can be credited
 * back, but not charging VAT that is due leaves the tenant owing SARS.
 * To be confirmed by the tenant's tax adviser; see NOTES-FUEL-02.
 */
public final class FuelVatRules {

    public enum Treatment {
        /** s11(1)(h): petrol, diesel, biodiesel. */
        ZERO_FUEL_LEVY,
        /** s11(1)(l): marked illuminating paraffin. */
        ZERO_MARKED_PARAFFIN,
        /** Illuminating paraffin that is not marked: standard rate, and the line says so. */
        STANDARD_UNMARKED_PARAFFIN,
        STANDARD;

        public boolean zeroRated() { return this == ZERO_FUEL_LEVY || this == ZERO_MARKED_PARAFFIN; }
    }

    private FuelVatRules() {}

    public static Treatment treatmentOf(String fuelType) {
        String f = fuelType == null ? "" : fuelType.trim().toUpperCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        if (f.isEmpty()) return Treatment.STANDARD;
        // Diesel and petrol in every grade the screens use: DIESEL, DIESEL_50PPM, PETROL_95, ULP_95, LRP, BIODIESEL.
        if (f.startsWith("DIESEL") || f.startsWith("BIODIESEL") || f.startsWith("PETROL")
                || f.startsWith("ULP") || f.startsWith("LRP") || f.startsWith("ULS")) {
            return Treatment.ZERO_FUEL_LEVY;
        }
        // Unmarked paraffin is checked first: it also starts with PARAFFIN, and must never be zero-rated by that rule.
        if (f.contains("UNMARKED")) return Treatment.STANDARD_UNMARKED_PARAFFIN;
        // Paraffin sold by fuel distributors is illuminating paraffin, which must be marked to be sold as such.
        if (f.startsWith("PARAFFIN") || f.startsWith("ILLUMINATING_PARAFFIN") || f.startsWith("ILLUMINATING_KEROSENE")) {
            return Treatment.ZERO_MARKED_PARAFFIN;
        }
        return Treatment.STANDARD;
    }

    /** The rate for the line: 0 for zero-rated products, otherwise the tenant's standard rate (0 if not registered). */
    public static BigDecimal rateFor(String fuelType, BigDecimal standardRate) {
        if (standardRate == null) return BigDecimal.ZERO;
        return treatmentOf(fuelType).zeroRated() ? BigDecimal.ZERO : standardRate;
    }

    /** How the product is named on the invoice line, so the document supports the zero rating. */
    public static String productLabel(String fuelType) {
        String raw = fuelType == null || fuelType.isBlank() ? "Fuel" : fuelType.trim();
        return switch (treatmentOf(fuelType)) {
            case ZERO_MARKED_PARAFFIN -> "Marked illuminating paraffin (zero-rated, s11(1)(l))";
            case ZERO_FUEL_LEVY -> raw.replace('_', ' ') + " (zero-rated, s11(1)(h))";
            case STANDARD_UNMARKED_PARAFFIN -> "Unmarked illuminating paraffin (standard-rated)";
            case STANDARD -> raw.replace('_', ' ');
        };
    }
}
