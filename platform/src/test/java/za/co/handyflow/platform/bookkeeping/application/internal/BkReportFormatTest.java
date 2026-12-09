package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BkReportFormatTest {
    @Test void groupsThousandsWithSpaces() {
        assertEquals("1 234 567.80", BkReportFormat.figure(new BigDecimal("1234567.8")));
        assertEquals("999.00", BkReportFormat.figure(new BigDecimal("999")));
        assertEquals("1 000.00", BkReportFormat.figure(new BigDecimal("1000")));
    }
    @Test void negativeGetsAMinusAndZeroDoesNot() {
        assertEquals("-2 500.50", BkReportFormat.figure(new BigDecimal("-2500.5")));
        assertEquals("0.00", BkReportFormat.figure(BigDecimal.ZERO));
        assertEquals("0.00", BkReportFormat.figure(new BigDecimal("-0.004")));
        assertEquals("0.00", BkReportFormat.figure(null));
    }
    @Test void roundsToTwoDecimals() {
        assertEquals("10.01", BkReportFormat.figure(new BigDecimal("10.005")));
    }
    @Test void resultWordFollowsTheSign() {
        assertEquals("Net loss", BkReportFormat.resultWord(new BigDecimal("-1")));
        assertEquals("Net profit", BkReportFormat.resultWord(BigDecimal.ZERO));
        assertEquals("Net profit", BkReportFormat.resultWord(new BigDecimal("5")));
    }
}
