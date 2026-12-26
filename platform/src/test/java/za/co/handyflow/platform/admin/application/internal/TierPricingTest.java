package za.co.handyflow.platform.admin.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.admin.application.internal.TierPricing.*;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class TierPricingTest {

    @Test
    void classifiesChanges() {
        assertEquals(ChangeKind.NEW, TierPricing.classify(null, 2));
        assertEquals(ChangeKind.UPGRADE, TierPricing.classify(2, 3));
        assertEquals(ChangeKind.DOWNGRADE, TierPricing.classify(3, 2));
        assertEquals(ChangeKind.SAME_TIER, TierPricing.classify(3, 3));
    }

    @Test
    void downgradeWaitsForEndOfPaidPeriodButUpgradeDoesNot() {
        LocalDate end = LocalDate.parse("2026-08-01");
        assertEquals(end, TierPricing.changeEffective(ChangeKind.DOWNGRADE, LocalDate.parse("2026-07-10"), end));
        assertEquals(LocalDate.parse("2026-09-01"), TierPricing.changeEffective(ChangeKind.DOWNGRADE, LocalDate.parse("2026-09-01"), end));
        assertEquals(LocalDate.parse("2026-07-10"), TierPricing.changeEffective(ChangeKind.UPGRADE, LocalDate.parse("2026-07-10"), end));
    }

    @Test
    void periodBoundaries() {
        LocalDate start = LocalDate.parse("2026-03-15");
        assertEquals(LocalDate.parse("2026-07-01"), TierPricing.periodStart(Period.MONTHLY, start, LocalDate.parse("2026-07-20")));
        assertEquals(LocalDate.parse("2026-08-01"), TierPricing.periodEnd(Period.MONTHLY, start, LocalDate.parse("2026-07-20")));
        assertEquals(LocalDate.parse("2027-03-15"), TierPricing.periodStart(Period.ANNUAL, start, LocalDate.parse("2027-05-01")));
        assertEquals(LocalDate.parse("2028-03-15"), TierPricing.periodEnd(Period.ANNUAL, start, LocalDate.parse("2027-05-01")));
    }

    @Test
    void upgradeProrationIsDifferenceForRemainingDays() {
        // July has 31 days; upgrading on 17 July leaves 15 days. (200 - 100) * 15 / 31 = 48.39
        BigDecimal r = TierPricing.prorateUpgrade(new BigDecimal("100"), new BigDecimal("200"),
                LocalDate.parse("2026-07-17"), LocalDate.parse("2026-07-01"), LocalDate.parse("2026-08-01"));
        assertEquals(new BigDecimal("48.39"), r);
    }

    @Test
    void prorationIsZeroWhenNotApplicable() {
        LocalDate s = LocalDate.parse("2026-07-01"), e = LocalDate.parse("2026-08-01");
        assertEquals(BigDecimal.ZERO, TierPricing.prorateUpgrade(null, new BigDecimal("200"), LocalDate.parse("2026-07-10"), s, e));
        assertEquals(BigDecimal.ZERO, TierPricing.prorateUpgrade(new BigDecimal("200"), new BigDecimal("100"), LocalDate.parse("2026-07-10"), s, e));
        assertEquals(BigDecimal.ZERO, TierPricing.prorateUpgrade(new BigDecimal("100"), new BigDecimal("200"), e, s, e));
    }

    @Test
    void unitsAboveTheIncludedNumberAddToThePrice() {
        assertEquals(new BigDecimal("9040.20"), TierPricing.withUnits(new BigDecimal("2999"), new BigDecimal("13.73"), 100, 540));
        assertEquals(new BigDecimal("2999.00"), TierPricing.withUnits(new BigDecimal("2999"), new BigDecimal("19"), 100, 65));
        assertEquals(new BigDecimal("2999.00"), TierPricing.withUnits(new BigDecimal("2999"), new BigDecimal("19"), 100, null));
    }
}
