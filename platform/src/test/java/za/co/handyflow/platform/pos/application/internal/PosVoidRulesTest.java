package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class PosVoidRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);

    @Test
    void aSaleInTheOpenShiftCanBeVoided() {
        assertThat(PosVoidRules.refusal(true, false, false, TODAY.minusDays(1), TODAY)).isEmpty();
    }

    @Test
    void aSaleInAClosedShiftMustBeRefunded() {
        assertThat(PosVoidRules.refusal(true, true, false, TODAY, TODAY)).contains(PosVoidRules.SHIFT_CLOSED);
    }

    @Test
    void aSaleOutsideAnyShiftCanOnlyBeVoidedOnItsOwnDay() {
        assertThat(PosVoidRules.refusal(false, false, false, TODAY, TODAY)).isEmpty();
        assertThat(PosVoidRules.refusal(false, false, false, TODAY.minusDays(1), TODAY)).contains(PosVoidRules.NOT_TODAY);
    }

    @Test
    void anAccountSaleWithAnInvoiceCannotBeVoided() {
        assertThat(PosVoidRules.refusal(true, false, true, TODAY, TODAY)).contains(PosVoidRules.INVOICE_LINKED);
    }
}
