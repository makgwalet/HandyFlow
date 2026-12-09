package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

/** Rules for the register of external confirmations. Pure, so tested without Spring or a database. */
public final class ConfirmationRules {

    private ConfirmationRules() {}

    public static final Set<String> TYPES = Set.of("BANK", "DEBTOR", "CREDITOR", "LEGAL", "OTHER");

    public static String detailProblem(String type, String party, String currency, BigDecimal bookAmount) {
        if (type == null || !TYPES.contains(type)) return "Choose the type of confirmation";
        if (party == null || party.isBlank()) return "Name who is being asked to confirm";
        if (party.trim().length() > 200) return "The name is too long (200 characters at most)";
        if (currency != null && !currency.isBlank() && !currency.trim().matches("[A-Za-z]{3}")) return "The currency is a three-letter code";
        if (bookAmount != null && bookAmount.abs().compareTo(new BigDecimal("9999999999999.99")) > 0) return "The amount is too large";
        return null;
    }

    public static String editProblem(String status) {
        return "DRAFT".equals(status) ? null : "Only a confirmation that has not been sent can be edited";
    }

    public static String sendProblem(String status, LocalDate sentOn, LocalDate dueOn, LocalDate today) {
        if (!"DRAFT".equals(status)) return "Only a confirmation that has not been sent can be sent";
        if (sentOn == null) return "Give the date it was sent";
        if (sentOn.isAfter(today)) return "The date sent cannot be in the future";
        if (dueOn != null && dueOn.isBefore(sentOn)) return "The reply date cannot be before the date sent";
        return null;
    }

    /** The reply may be recorded while sent, or late after the no-reply route was started. A difference to the books needs its explanation. */
    public static String replyProblem(String status, LocalDate sentOn, LocalDate repliedOn, BigDecimal bookAmount, BigDecimal replyAmount, String differenceNote, LocalDate today) {
        if (!"SENT".equals(status) && !"NO_REPLY".equals(status)) return "Only a confirmation that has been sent can have a reply recorded";
        if (repliedOn == null) return "Give the date the reply was received";
        if (repliedOn.isAfter(today)) return "The reply date cannot be in the future";
        if (sentOn != null && repliedOn.isBefore(sentOn)) return "The reply cannot be dated before the confirmation was sent";
        if (bookAmount != null && replyAmount == null) return "Enter the amount the other party confirmed";
        if (differs(bookAmount, replyAmount) && (differenceNote == null || differenceNote.isBlank())) return "The reply differs from the books; record the explanation";
        if (differenceNote != null && differenceNote.length() > 5000) return "The explanation is too long (5 000 characters at most)";
        return null;
    }

    public static String noReplyProblem(String status, String alternativeNote) {
        if (!"SENT".equals(status)) return "Only a confirmation that has been sent can be marked as not replied";
        if (alternativeNote == null || alternativeNote.isBlank()) return "Record the alternative procedures performed";
        return null;
    }

    public static String cancelProblem(String status, String reason) {
        if (!"DRAFT".equals(status) && !"SENT".equals(status)) return "This confirmation can no longer be cancelled";
        if (reason == null || reason.isBlank()) return "Say why it is cancelled";
        return null;
    }

    public static boolean differs(BigDecimal book, BigDecimal reply) {
        return book != null && reply != null && book.compareTo(reply) != 0;
    }

    public static BigDecimal difference(BigDecimal book, BigDecimal reply) {
        return book == null || reply == null ? null : reply.subtract(book);
    }

    public static boolean overdue(String status, LocalDate dueOn, LocalDate today) {
        return "SENT".equals(status) && dueOn != null && dueOn.isBefore(today);
    }
}
