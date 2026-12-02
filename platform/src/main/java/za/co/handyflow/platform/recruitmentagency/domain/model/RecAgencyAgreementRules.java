package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Set;

/** Rules for a client agreement (terms of business or mandate). Pure rules, no database. */
public final class RecAgencyAgreementRules {

    public static final Set<String> TYPES = Set.of("TERMS_OF_BUSINESS", "RETAINER", "EXCLUSIVE_MANDATE", "CONTINGENT_MANDATE");

    private RecAgencyAgreementRules() {}

    /** Null when the details are usable, otherwise what to tell the person. */
    public static String problem(String type, String title, BigDecimal feePct, Integer guaranteeDays, Integer paymentTermsDays,
                                 LocalDate validFrom, LocalDate validTo) {
        if (type == null || !TYPES.contains(type)) return "Choose a valid agreement type.";
        if (title == null || title.isBlank()) return "Give the agreement a title.";
        if (title.length() > 200) return "The title is too long (200 characters at most).";
        if (validFrom == null) return "Enter the date the agreement starts.";
        if (validTo != null && validTo.isBefore(validFrom)) return "The end date cannot be before the start date.";
        if (feePct != null && (feePct.signum() < 0 || feePct.compareTo(new BigDecimal("100")) > 0)) return "The fee must be between 0% and 100%.";
        if (guaranteeDays != null && guaranteeDays < 0) return "The guarantee period cannot be negative.";
        if (paymentTermsDays != null && paymentTermsDays < 0) return "The payment terms cannot be negative.";
        return null;
    }

    /** True when the agreement can be relied on today. */
    public static boolean inForce(String status, LocalDate validFrom, LocalDate validTo, LocalDate today) {
        return "ACTIVE".equals(status) && validFrom != null && !today.isBefore(validFrom) && (validTo == null || !today.isAfter(validTo));
    }

    public static void checkEdit(String status) {
        if (!"DRAFT".equals(status)) {
            throw new HandyFlowException("Only a draft agreement can be edited. This one is " + status, HttpStatus.CONFLICT, "AGREEMENT_NOT_DRAFT");
        }
    }

    public static void checkActivate(String status, LocalDate validTo, LocalDate today) {
        if (!"DRAFT".equals(status)) {
            throw new HandyFlowException("Only a draft agreement can be activated. This one is " + status, HttpStatus.CONFLICT, "AGREEMENT_NOT_DRAFT");
        }
        if (validTo != null && validTo.isBefore(today)) {
            throw new HandyFlowException("This agreement has already ended. Change its dates first", HttpStatus.CONFLICT, "AGREEMENT_EXPIRED");
        }
    }

    public static void checkTerminate(String status) {
        if (!"ACTIVE".equals(status)) {
            throw new HandyFlowException("Only an active agreement can be terminated. This one is " + status, HttpStatus.CONFLICT, "AGREEMENT_NOT_ACTIVE");
        }
    }
}
