package za.co.handyflow.platform.fleet.domain.model;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Legal checks before a vehicle goes out with a driver (National Road Traffic Act). Pure functions so they are easy to test.
 * A problem is a sentence the dispatcher can act on; null / empty means the vehicle may go.
 */
public final class DispatchRules {
    private DispatchRules() {}

    /** Mass limits for the licence codes: B up to 3 500 kg, C1 up to 16 000 kg, C above that. */
    public static final int B_MAX_KG = 3_500;
    public static final int C1_MAX_KG = 16_000;

    /** What a licence code lets its holder drive: 0 = none of the car/truck classes, 1 = B, 2 = C1, 3 = C; and whether it covers a heavy trailer. */
    private record Ability(int rank, boolean trailer) {}

    private static Ability ability(String code) {
        if (code == null) return null;
        return switch (code.trim().toUpperCase(Locale.ROOT)) {
            case "A", "A1" -> new Ability(0, false);
            case "B" -> new Ability(1, false);
            case "EB" -> new Ability(1, true);
            case "C1" -> new Ability(2, false);
            case "EC1" -> new Ability(2, true);
            case "C" -> new Ability(3, false);
            case "EC" -> new Ability(3, true);
            default -> null;
        };
    }

    /** Licence code the vehicle needs, by its mass (rigid) and whether a heavy trailer is coupled. */
    public static String requiredCode(Integer gvmKg, boolean trailerCoupled) {
        if (gvmKg == null) return null;
        int rank = gvmKg <= B_MAX_KG ? 1 : gvmKg <= C1_MAX_KG ? 2 : 3;
        String base = rank == 1 ? "B" : rank == 2 ? "C1" : "C";
        if (!trailerCoupled) return base;
        return rank == 1 ? "EB" : rank == 2 ? "EC1" : "EC";
    }

    /** Null when the driver's licence code covers the vehicle; otherwise why not. Skipped (null) when the vehicle's mass is not recorded. */
    public static String licenceCodeProblem(String driverName, String driverCode, Integer gvmKg, boolean trailerCoupled) {
        String need = requiredCode(gvmKg, trailerCoupled);
        if (need == null) return null;
        Ability have = ability(driverCode);
        if (have == null) {
            return driverName + " has no recognised licence code recorded (" + (driverCode == null || driverCode.isBlank() ? "blank" : driverCode)
                    + "). This vehicle needs code " + need + ". Record the code on the driver first.";
        }
        Ability want = ability(need);
        if (have.rank() < want.rank() || (want.trailer() && !have.trailer())) {
            return driverName + "'s licence code " + driverCode.trim().toUpperCase(Locale.ROOT) + " does not cover this vehicle ("
                    + gvmKg + " kg" + (trailerCoupled ? " with a trailer" : "") + ", needs code " + need + ").";
        }
        return null;
    }

    /** The vehicle's own papers: licence disc, roadworthy and insurance. A date that is not recorded is not treated as expired. */
    public static List<String> vehiclePapersProblems(String registration, LocalDate disc, LocalDate roadworthy, LocalDate insurance, LocalDate today) {
        List<String> out = new ArrayList<>();
        if (disc != null && disc.isBefore(today)) out.add("licence disc expired on " + disc);
        if (roadworthy != null && roadworthy.isBefore(today)) out.add("roadworthy certificate expired on " + roadworthy);
        if (insurance != null && insurance.isBefore(today)) out.add("insurance expired on " + insurance);
        if (out.isEmpty()) return out;
        return List.of(registration + " cannot be used: " + String.join("; ", out) + ".");
    }

    /** A PrDP that is required must have an expiry date on record and must not have passed it. Null when fine. */
    public static String prdpProblem(String driverName, boolean required, LocalDate expiry, LocalDate today) {
        if (!required) return null;
        if (expiry == null) return driverName + " needs a PrDP but no expiry date is recorded. Record the PrDP first.";
        if (expiry.isBefore(today)) return driverName + "'s PrDP expired on " + expiry;
        return null;
    }
}
