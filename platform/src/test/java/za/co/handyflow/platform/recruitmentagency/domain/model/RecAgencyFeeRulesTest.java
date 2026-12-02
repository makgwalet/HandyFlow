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

    private static final java.time.LocalDate INV = java.time.LocalDate.of(2026, 12, 2);

    @Test
    void aChosenDueDateWins() {
        assertThat(RecAgencyFeeRules.dueDate(INV, INV.plusDays(7), 45)).isEqualTo(INV.plusDays(7));
        assertThat(RecAgencyFeeRules.dueDate(INV, INV, null)).isEqualTo(INV);
    }

    @Test
    void withoutAChosenDateTheAgreementTermsApplyElseThirtyDays() {
        assertThat(RecAgencyFeeRules.dueDate(INV, null, 45)).isEqualTo(INV.plusDays(45));
        assertThat(RecAgencyFeeRules.dueDate(INV, null, 0)).isEqualTo(INV);
        assertThat(RecAgencyFeeRules.dueDate(INV, null, null)).isEqualTo(INV.plusDays(30));
    }

    @org.junit.jupiter.api.Test
    void aDueDateBeforeTheInvoiceDateIsRefused() {
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> RecAgencyFeeRules.dueDate(INV, INV.minusDays(1), null))
                .isInstanceOf(za.co.handyflow.platform.shared.HandyFlowException.class).hasMessageContaining("before the invoice date");
    }
}
