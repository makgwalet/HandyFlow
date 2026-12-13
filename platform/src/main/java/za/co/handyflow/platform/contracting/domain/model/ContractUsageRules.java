package za.co.handyflow.platform.contracting.domain.model;

import java.time.Instant;
import java.time.LocalDate;

/** What is counted, and which month a count belongs to (the South African calendar month). */
public final class ContractUsageRules {
    private ContractUsageRules() {}

    public static final String CONTRACTS_CREATED = "CONTRACTS_CREATED";
    public static final String SIGNING_REQUESTS  = "SIGNING_REQUESTS";   // one per signer a link is sent to
    public static final String SIGNATURES        = "SIGNATURES";
    public static final String OTP_SMS           = "OTP_SMS";
    public static final String OTP_EMAIL         = "OTP_EMAIL";

    public static LocalDate period(Instant at) {
        return at.atZone(ContractClock.ZONE).toLocalDate().withDayOfMonth(1);
    }
}
