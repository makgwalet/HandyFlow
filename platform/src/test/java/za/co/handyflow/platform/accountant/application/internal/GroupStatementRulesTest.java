package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class GroupStatementRulesTest {
    @Test void daysOverdueIsNeverNegative() {
        LocalDate today = LocalDate.of(2026, 12, 3);
        assertEquals(0, GroupStatementRules.daysOverdue(LocalDate.of(2026, 12, 10), today));
        assertEquals(0, GroupStatementRules.daysOverdue(today, today));
        assertEquals(3, GroupStatementRules.daysOverdue(LocalDate.of(2026, 11, 30), today));
    }

    @Test void bucketsBreakAtThirtySixtyAndNinety() {
        assertEquals("CURRENT", GroupStatementRules.bucket(0));
        assertEquals("D1_30", GroupStatementRules.bucket(1));
        assertEquals("D1_30", GroupStatementRules.bucket(30));
        assertEquals("D31_60", GroupStatementRules.bucket(31));
        assertEquals("D31_60", GroupStatementRules.bucket(60));
        assertEquals("D61_90", GroupStatementRules.bucket(61));
        assertEquals("D61_90", GroupStatementRules.bucket(90));
        assertEquals("OVER_90", GroupStatementRules.bucket(91));
    }

    @Test void balanceIsTotalLessPaymentsAndNotBelowZero() {
        assertEquals(new BigDecimal("600.00"), GroupStatementRules.balance(new BigDecimal("1000.00"), new BigDecimal("400.00")));
        assertEquals(new BigDecimal("1000.00"), GroupStatementRules.balance(new BigDecimal("1000.00"), null));
        assertEquals(0, GroupStatementRules.balance(new BigDecimal("100"), new BigDecimal("150")).signum());
    }
}
