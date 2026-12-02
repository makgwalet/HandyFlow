package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Which fee percentage and guarantee period a placement is charged at. In order: the client's agreement in force, the client's own
 * override, the agency default. Pure rules.
 */
public final class RecAgencyFeeRules {

    public static final String AGREEMENT = "AGREEMENT";
    public static final String CLIENT = "CLIENT";
    public static final String AGENCY_DEFAULT = "AGENCY_DEFAULT";
    public static final String REPLACEMENT = "REPLACEMENT";

    private RecAgencyFeeRules() {}

    /** @param agreementId the agreement the figures came from, null when none was used */
    public record Resolved(BigDecimal pct, Integer guaranteeDays, String source, UUID agreementId) {}

    public static Resolved resolve(UUID agreementId, BigDecimal agreementPct, Integer agreementGuaranteeDays,
                                   BigDecimal clientPct, Integer clientGuaranteeDays, BigDecimal agencyDefaultPct) {
        BigDecimal pct;
        String source;
        if (agreementPct != null) { pct = agreementPct; source = AGREEMENT; }
        else if (clientPct != null) { pct = clientPct; source = CLIENT; }
        else { pct = agencyDefaultPct; source = AGENCY_DEFAULT; }
        Integer days = agreementGuaranteeDays != null ? agreementGuaranteeDays : clientGuaranteeDays;
        boolean usedAgreement = agreementPct != null || agreementGuaranteeDays != null;
        return new Resolved(pct, days, source, usedAgreement ? agreementId : null);
    }

    /** Payment terms used when neither the invoice nor an agreement in force says otherwise. */
    public static final int DEFAULT_PAYMENT_TERMS_DAYS = 30;

    /**
     * When an invoice falls due: the date the user chose, otherwise the payment terms of the client's agreement in force, otherwise
     * {@value #DEFAULT_PAYMENT_TERMS_DAYS} days. A chosen date before the invoice date is refused.
     */
    public static java.time.LocalDate dueDate(java.time.LocalDate invoiceDate, java.time.LocalDate requested, Integer agreementTermsDays) {
        if (requested != null) {
            if (requested.isBefore(invoiceDate)) {
                throw new za.co.handyflow.platform.shared.HandyFlowException("The due date cannot be before the invoice date",
                        org.springframework.http.HttpStatus.BAD_REQUEST, "INVALID_DUE_DATE");
            }
            return requested;
        }
        return invoiceDate.plusDays(agreementTermsDays != null && agreementTermsDays >= 0 ? agreementTermsDays : DEFAULT_PAYMENT_TERMS_DAYS);
    }

    /** A candidate placed to replace one who failed their guarantee carries no fee; the new placement has its own guarantee. */
    public static Resolved replacement(Integer guaranteeDays) {
        return new Resolved(BigDecimal.ZERO, guaranteeDays, REPLACEMENT, null);
    }
}
