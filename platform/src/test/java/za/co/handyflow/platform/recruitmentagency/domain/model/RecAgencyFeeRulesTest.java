package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Where a placement's fee and guarantee come from: agreement, then client, then agency default. */
class RecAgencyFeeRulesTest {

    private static final BigDecimal DEFAULT = new BigDecimal("15.00");

    @Test
    void anAgreementWinsOverTheClientAndTheDefault() {
        UUID agreement = UUID.randomUUID();
        var r = RecAgencyFeeRules.resolve(agreement, new BigDecimal("20.00"), 120, new BigDecimal("18.00"), 90, DEFAULT);
        assertThat(r.pct()).isEqualByComparingTo("20.00");
        assertThat(r.guaranteeDays()).isEqualTo(120);
        assertThat(r.source()).isEqualTo(RecAgencyFeeRules.AGREEMENT);
        assertThat(r.agreementId()).isEqualTo(agreement);
    }

    @Test
    void withoutAnAgreementTheClientRateApplies() {
        var r = RecAgencyFeeRules.resolve(null, null, null, new BigDecimal("18.00"), 90, DEFAULT);
        assertThat(r.pct()).isEqualByComparingTo("18.00");
        assertThat(r.guaranteeDays()).isEqualTo(90);
        assertThat(r.source()).isEqualTo(RecAgencyFeeRules.CLIENT);
        assertThat(r.agreementId()).isNull();
    }

    @Test
    void withNeitherTheAgencyDefaultApplies() {
        var r = RecAgencyFeeRules.resolve(null, null, null, null, null, DEFAULT);
        assertThat(r.pct()).isEqualByComparingTo("15.00");
        assertThat(r.source()).isEqualTo(RecAgencyFeeRules.AGENCY_DEFAULT);
    }
}
