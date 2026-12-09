package za.co.handyflow.platform.debtcollection.application.internal;

import za.co.handyflow.platform.debtcollection.domain.model.CaseStatus;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;

/** Pure checks for a settlement offer (a debtor pays less than the full balance in full and final settlement). Each returns a sentence, or null when fine. */
public final class SettlementRules {
    private SettlementRules() {}

    public static final int MIN_REASON = 5;
    public static final int MAX_DAYS_VALID = 365;
    private static final Set<CaseStatus> FINISHED = EnumSet.of(CaseStatus.CLOSED, CaseStatus.WRITTEN_OFF, CaseStatus.SETTLED);

    public static String requestProblem(CaseStatus status, BigDecimal outstanding, BigDecimal offered, LocalDate validUntil, LocalDate today, String reason) {
        if (status == null || FINISHED.contains(status)) return "This case is already finished, so no settlement can be offered.";
        if (outstanding == null || outstanding.signum() <= 0) return "Nothing is outstanding on this case.";
        if (offered == null || offered.signum() <= 0) return "Enter the amount the debtor will pay (more than zero).";
        if (offered.scale() > 2) return "The amount can have at most two decimals.";
        if (offered.compareTo(outstanding) >= 0) return "A settlement must be less than the amount outstanding. To collect the full amount, use a payment plan.";
        if (validUntil == null) return "Enter the date the offer is open until.";
        if (validUntil.isBefore(today)) return "The date the offer is open until cannot be in the past.";
        if (validUntil.isAfter(today.plusDays(MAX_DAYS_VALID))) return "An offer cannot stay open for more than " + MAX_DAYS_VALID + " days.";
        if (reason == null || reason.trim().length() < MIN_REASON) return "Give a reason of at least " + MIN_REASON + " characters.";
        return null;
    }

    /** Checked again at approval: the case may have changed, and an offer must still be open on the day it is approved. */
    public static String approvalProblem(String offerStatus, CaseStatus caseStatus, LocalDate validUntil, LocalDate today) {
        if (!"PENDING".equals(offerStatus)) return "This offer is already " + (offerStatus == null ? "decided" : offerStatus) + ".";
        if (caseStatus == null || FINISHED.contains(caseStatus)) return "The case has been finished since this was offered.";
        if (validUntil != null && validUntil.isBefore(today)) return "This offer has run past its date. Reject it and make a new one.";
        return null;
    }

    public static String rejectProblem(String offerStatus, String note) {
        if (!"PENDING".equals(offerStatus)) return "This offer is already " + (offerStatus == null ? "decided" : offerStatus) + ".";
        if (note == null || note.trim().length() < MIN_REASON) return "Give a reason for declining (at least " + MIN_REASON + " characters).";
        return null;
    }

    public static String closeProblem(String offerStatus) {
        return "APPROVED".equals(offerStatus) ? null : "Only an approved offer can be closed.";
    }

    /** Percentage off the amount outstanding, one decimal. */
    public static BigDecimal discountPercent(BigDecimal outstanding, BigDecimal offered) {
        if (outstanding == null || offered == null || outstanding.signum() <= 0) return BigDecimal.ZERO;
        return outstanding.subtract(offered).multiply(BigDecimal.valueOf(100)).divide(outstanding, 1, RoundingMode.HALF_UP);
    }

    public enum Progress { WAITING, OPEN, MET, EXPIRED }

    /** Where an offer stands. Only meaningful for PENDING (waiting) and APPROVED; others report WAITING = not live. */
    public static Progress progress(String status, BigDecimal offered, BigDecimal paidSinceApproval, LocalDate validUntil, LocalDate today) {
        if ("PENDING".equals(status)) return Progress.WAITING;
        if (!"APPROVED".equals(status)) return Progress.WAITING;
        BigDecimal paid = paidSinceApproval == null ? BigDecimal.ZERO : paidSinceApproval;
        if (offered != null && paid.compareTo(offered) >= 0) return Progress.MET;
        if (validUntil != null && validUntil.isBefore(today)) return Progress.EXPIRED;
        return Progress.OPEN;
    }

    public static BigDecimal stillToPay(BigDecimal offered, BigDecimal paidSinceApproval) {
        BigDecimal paid = paidSinceApproval == null ? BigDecimal.ZERO : paidSinceApproval;
        BigDecimal left = (offered == null ? BigDecimal.ZERO : offered).subtract(paid);
        return left.signum() < 0 ? BigDecimal.ZERO : left;
    }
}
