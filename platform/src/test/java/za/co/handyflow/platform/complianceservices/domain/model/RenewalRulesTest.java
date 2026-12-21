package za.co.handyflow.platform.complianceservices.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RenewalRulesTest {

    private static final UUID BY = UUID.randomUUID();
    private static final LocalDate START = LocalDate.of(2027, 3, 1);

    private static ComplianceAgreement active(boolean autoRenew, LocalDate end, String amount) {
        ComplianceAgreement a = ComplianceAgreement.draft(TenantId.generate(), UUID.randomUUID(), UUID.randomUUID(), "CA-000001", new BigDecimal("18000"),
                new BigDecimal("20700"), "ZAR", new ComplianceAgreement.Terms("Annual", START, end, "MONTHLY", new BigDecimal(amount), START, autoRenew, 30, null, null), BY);
        a.activate(BY, "Signed by the director, emailed back");
        return a;
    }

    @Test
    @DisplayName("Due only when active, set to renew, has an end date, and the end date has come")
    void due() {
        LocalDate end = LocalDate.of(2028, 2, 29);
        assertThat(RenewalRules.due("ACTIVE", true, end, end)).isTrue();
        assertThat(RenewalRules.due("ACTIVE", true, end, end.minusDays(1))).isFalse();
        assertThat(RenewalRules.due("ACTIVE", false, end, end.plusDays(5))).isFalse();
        assertThat(RenewalRules.due("ACTIVE", true, null, end)).isFalse();
        assertThat(RenewalRules.due("SUSPENDED", true, end, end.plusDays(5))).isFalse();
        assertThat(RenewalRules.due("ENDED", true, end, end.plusDays(5))).isFalse();
    }

    @Test
    @DisplayName("A term of whole months is measured; anything else counts as twelve")
    void termMonths() {
        assertThat(RenewalRules.termMonths(LocalDate.of(2027, 3, 1), LocalDate.of(2028, 2, 29))).isEqualTo(12);
        assertThat(RenewalRules.termMonths(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 8, 31))).isEqualTo(6);
        assertThat(RenewalRules.termMonths(LocalDate.of(2027, 3, 1), LocalDate.of(2027, 3, 20))).isEqualTo(12);
        assertThat(RenewalRules.termMonths(LocalDate.of(2027, 3, 5), LocalDate.of(2028, 5, 3))).isEqualTo(12);
        assertThat(RenewalRules.termMonths(null, null)).isEqualTo(12);
    }

    @Test
    @DisplayName("The next term starts the day after the end and runs the same number of months")
    void nextEnd() {
        assertThat(RenewalRules.nextEnd(LocalDate.of(2028, 2, 29), 12)).isEqualTo(LocalDate.of(2029, 2, 28));
        assertThat(RenewalRules.nextEnd(LocalDate.of(2027, 8, 31), 6)).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(RenewalRules.nextEnd(LocalDate.of(2027, 12, 31), 12)).isEqualTo(LocalDate.of(2028, 12, 31));
    }

    @Test
    @DisplayName("The yearly increase rounds to the cent; none leaves the fee alone")
    void escalate() {
        assertThat(RenewalRules.escalate(new BigDecimal("1500.00"), new BigDecimal("7.5"))).isEqualByComparingTo("1612.50");
        assertThat(RenewalRules.escalate(new BigDecimal("999.99"), new BigDecimal("6"))).isEqualByComparingTo("1059.99");
        assertThat(RenewalRules.escalate(new BigDecimal("1500.00"), null)).isEqualByComparingTo("1500.00");
        assertThat(RenewalRules.escalate(new BigDecimal("1500.00"), BigDecimal.ZERO)).isEqualByComparingTo("1500.00");
        assertThat(RenewalRules.escalationProblem(new BigDecimal("-1"))).contains("less than zero");
        assertThat(RenewalRules.escalationProblem(new BigDecimal("100.01"))).contains("more than 100");
        assertThat(RenewalRules.escalationProblem(new BigDecimal("100"))).isNull();
    }

    @Test
    @DisplayName("Renewing extends the term, raises the fee and counts the renewal")
    void renews() {
        ComplianceAgreement a = active(true, LocalDate.of(2028, 2, 29), "1500");
        a.setEscalation(new BigDecimal("10"));
        assertThat(a.renew(LocalDate.of(2028, 2, 28))).isZero();
        assertThat(a.renew(LocalDate.of(2028, 2, 29))).isEqualTo(1);
        assertThat(a.getEndDate()).isEqualTo(LocalDate.of(2029, 2, 28));
        assertThat(a.getBillingAmount()).isEqualByComparingTo("1650.00");
        assertThat(a.getRenewals()).isEqualTo(1);
        assertThat(a.getLastRenewedOn()).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(a.getTermMonths()).isEqualTo(12);
        assertThat(a.renew(LocalDate.of(2028, 3, 1))).isZero();         // running twice on the same night changes nothing
        assertThat(a.getBillingAmount()).isEqualByComparingTo("1650.00");
    }

    @Test
    @DisplayName("A run that was missed for a long time catches up one term at a time, each with the increase")
    void catchesUp() {
        ComplianceAgreement a = active(true, LocalDate.of(2028, 2, 29), "1000");
        a.setEscalation(new BigDecimal("10"));
        assertThat(a.renew(LocalDate.of(2030, 6, 1))).isEqualTo(3);
        assertThat(a.getEndDate()).isEqualTo(LocalDate.of(2031, 2, 28));
        assertThat(a.getBillingAmount()).isEqualByComparingTo("1331.00");
        assertThat(a.getRenewals()).isEqualTo(3);
    }

    @Test
    @DisplayName("Nothing renews when the agreement is not set to, is suspended, or has no end")
    void notRenewed() {
        assertThat(active(false, LocalDate.of(2028, 2, 29), "1500").renew(LocalDate.of(2029, 1, 1))).isZero();
        assertThat(active(true, null, "1500").renew(LocalDate.of(2029, 1, 1))).isZero();
        ComplianceAgreement s = active(true, LocalDate.of(2028, 2, 29), "1500");
        s.suspend("Client asked us to pause the work");
        assertThat(s.renew(LocalDate.of(2029, 1, 1))).isZero();
    }

    @Test
    @DisplayName("The yearly increase can be set before activation but not on a closed agreement")
    void escalationRules() {
        ComplianceAgreement a = active(true, LocalDate.of(2028, 2, 29), "1500");
        assertThatThrownBy(() -> a.setEscalation(new BigDecimal("150"))).isInstanceOf(IllegalArgumentException.class);
        a.setEscalation(null);
        assertThat(a.getEscalationPercent()).isEqualByComparingTo("0");
        a.end(BY, LocalDate.of(2027, 9, 1), "Client moved to another practice");
        assertThatThrownBy(() -> a.setEscalation(new BigDecimal("5"))).isInstanceOf(IllegalStateException.class);
    }
}
