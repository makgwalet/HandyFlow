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
}
