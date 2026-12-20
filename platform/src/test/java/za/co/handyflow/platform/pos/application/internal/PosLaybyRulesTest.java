package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class PosLaybyRulesTest {
    private static BigDecimal b(String s) { return new BigDecimal(s); }

    @Test void settingsAreChecked() {
        assertThat(PosLaybyRules.settingsProblem(b("10"), b("50"), 6, b("10"))).isNull();
        assertThat(PosLaybyRules.settingsProblem(b("51"), b("50"), 6, b("10"))).isNotNull();
        assertThat(PosLaybyRules.settingsProblem(b("10"), b("-1"), 6, b("10"))).isNotNull();
        assertThat(PosLaybyRules.settingsProblem(b("10"), b("50"), 13, b("10"))).isNotNull();
        assertThat(PosLaybyRules.settingsProblem(b("10"), b("50"), 6, b("101"))).isNotNull();
    }

    @Test void theDepositIsAtLeastThePercentageRoundedUp() {
        assertThat(PosLaybyRules.minimumDeposit(b("1000"), b("10"))).isEqualByComparingTo("100.00");
        assertThat(PosLaybyRules.minimumDeposit(b("99.99"), b("10"))).isEqualByComparingTo("10.00");
        assertThat(PosLaybyRules.minimumDeposit(b("100"), b("0"))).isEqualByComparingTo("0.01");
        assertThat(PosLaybyRules.depositProblem(b("100"), b("1000"), b("10"))).isNull();
        assertThat(PosLaybyRules.depositProblem(b("99.99"), b("1000"), b("10"))).contains("at least R100.00");
        assertThat(PosLaybyRules.depositProblem(b("1000.01"), b("1000"), b("10"))).contains("ordinary sale");
        assertThat(PosLaybyRules.depositProblem(null, b("1000"), b("10"))).isNotNull();
        assertThat(PosLaybyRules.depositProblem(b("100.001"), b("1000"), b("10"))).contains("two decimals");
    }

    @Test void aPaymentCannotExceedTheBalance() {
        assertThat(PosLaybyRules.paymentProblem(b("50"), b("50"))).isNull();
        assertThat(PosLaybyRules.paymentProblem(b("50.01"), b("50"))).contains("still owing");
        assertThat(PosLaybyRules.paymentProblem(b("0"), b("50"))).isNotNull();
        assertThat(PosLaybyRules.paymentProblem(b("-5"), b("50"))).isNotNull();
    }

    @Test void theCancellationFeeIsThePercentageAtLeastTheMinimumAndNeverMoreThanPaid() {
        assertThat(PosLaybyRules.cancelFee(b("1000"), b("500"), b("10"), b("50"))).isEqualByComparingTo("100.00");
        assertThat(PosLaybyRules.cancelFee(b("200"), b("100"), b("10"), b("50"))).isEqualByComparingTo("50.00");
        assertThat(PosLaybyRules.cancelFee(b("1000"), b("30"), b("10"), b("50"))).isEqualByComparingTo("30.00");
        assertThat(PosLaybyRules.cancelFee(b("1000"), b("0"), b("10"), b("50"))).isEqualByComparingTo("0");
    }

    @Test void termAndDueDate() {
        assertThat(PosLaybyRules.termProblem(null, 6)).isNull();
        assertThat(PosLaybyRules.termProblem(6, 6)).isNull();
        assertThat(PosLaybyRules.termProblem(7, 6)).isNotNull();
        assertThat(PosLaybyRules.termProblem(0, 6)).isNotNull();
        assertThat(PosLaybyRules.dueDate(LocalDate.of(2026, 12, 20), null, 6)).isEqualTo(LocalDate.of(2027, 6, 20));
        assertThat(PosLaybyRules.dueDate(LocalDate.of(2026, 12, 31), 2, 6)).isEqualTo(LocalDate.of(2027, 2, 28));
    }

    @Test void overdueOnlyWhileActive() {
        LocalDate today = LocalDate.of(2026, 12, 20);
        assertThat(PosLaybyRules.overdue("ACTIVE", today.minusDays(1), today)).isTrue();
        assertThat(PosLaybyRules.overdue("ACTIVE", today, today)).isFalse();
        assertThat(PosLaybyRules.overdue("COMPLETED", today.minusDays(9), today)).isFalse();
    }

    @Test void methodsAndNumbers() {
        assertThat(PosLaybyRules.methodProblem("CASH")).isNull();
        assertThat(PosLaybyRules.methodProblem("VOUCHER")).isNotNull();
        assertThat(PosLaybyRules.methodProblem(null)).isNotNull();
        assertThat(PosLaybyRules.number(42)).isEqualTo("LB00042");
        assertThat(PosLaybyRules.text("  hi ", 5)).isEqualTo("hi");
        assertThat(PosLaybyRules.text("toolong", 5)).isNull();
        assertThat(PosLaybyRules.text("  ", 5)).isNull();
    }
}
