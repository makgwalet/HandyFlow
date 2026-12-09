package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;

/** Rules for the flux review. The thresholds are the firm's own; nothing is assumed. Pure, so tested without Spring or a database. */
public final class FluxRules {

    private FluxRules() {}

    public static String settingsProblem(BigDecimal percent, BigDecimal amount) {
        if (percent != null && percent.signum() < 0) return "The percentage threshold cannot be negative";
        if (amount != null && amount.signum() < 0) return "The amount threshold cannot be negative";
        return null;
    }

    /** A line needs an explanation when it moved by at least the amount threshold or at least the percentage threshold. With no thresholds set nothing is flagged. */
    public static boolean flagged(BigDecimal change, BigDecimal changePercent, BigDecimal percentThreshold, BigDecimal amountThreshold) {
        if (change == null) return false;
        if (amountThreshold != null && change.abs().compareTo(amountThreshold) >= 0) return true;
        return percentThreshold != null && changePercent != null && changePercent.abs().compareTo(percentThreshold) >= 0;
    }

    public static String explanationProblem(String text) {
        if (text == null || text.isBlank()) return "Write the explanation";
        if (text.length() > 5000) return "The explanation is too long (5 000 characters at most)";
        return null;
    }
}
