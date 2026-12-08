package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class FeeNoteNewRulesTest {
    static final LocalDate D = LocalDate.of(2026, 12, 8);

    @Test void goodNote() { assertDoesNotThrow(() -> FeeNoteRules.checkNew(D, D.plusDays(30), new BigDecimal("10"))); }
    @Test void sameDayDueIsFine() { assertDoesNotThrow(() -> FeeNoteRules.checkNew(D, D, new BigDecimal("0.01"))); }
    @Test void dueBeforeInvoice() { assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkNew(D, D.minusDays(1), new BigDecimal("10"))); }
    @Test void zeroAmount() { assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkNew(D, D, BigDecimal.ZERO)); }
    @Test void negativeAmount() { assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkNew(D, D, new BigDecimal("-5"))); }
    @Test void missingDates() { assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkNew(null, D, BigDecimal.TEN)); }
}
