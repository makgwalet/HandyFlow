package za.co.handyflow.platform.earthmoving.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * What an own machine costs a project: the days it was on the project (each calendar day it was there counts, the day it arrived
 * and the day it left included, at least one) times its internal cost per day. Nothing here touches the database.
 */
public final class EquipmentCostRules {
    private EquipmentCostRules() {}

    public static final BigDecimal MAX_RATE = new BigDecimal("1000000");

    /** Checks a typed cost rate; null or blank clears it. Returns the rate to 2 places, or null. */
    public static BigDecimal checkRate(BigDecimal rate) {
        if (rate == null) return null;
        if (rate.signum() < 0) throw new IllegalArgumentException("The cost per day cannot be negative.");
        if (rate.compareTo(MAX_RATE) > 0) throw new IllegalArgumentException("The cost per day looks too large. Check the amount.");
        return rate.signum() == 0 ? null : rate.setScale(2, RoundingMode.HALF_UP);
    }

    /** Calendar days from arrival to departure, both days counted, never less than 1. */
    public static int days(Instant from, Instant to, ZoneId zone) {
        if (from == null || to == null) return 1;
        LocalDate a = from.atZone(zone).toLocalDate();
        LocalDate b = to.atZone(zone).toLocalDate();
        long n = java.time.temporal.ChronoUnit.DAYS.between(a, b) + 1;
        return (int) Math.max(1, Math.min(n, 3660));
    }

    /** Days times the rate; null when the machine has no cost rate (nothing to charge). */
    public static BigDecimal amount(BigDecimal ratePerDay, int days) {
        if (ratePerDay == null || ratePerDay.signum() <= 0 || days <= 0) return null;
        return ratePerDay.multiply(BigDecimal.valueOf(days)).setScale(2, RoundingMode.HALF_UP);
    }

    /** Only machines the business owns have a cost of its own; a hired-in machine is charged by its supplier's bill. */
    public static boolean chargeable(String ownershipType) {
        return ownershipType == null || ownershipType.isBlank() || "OWN".equals(ownershipType);
    }
}
