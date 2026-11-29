package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.domain.rules.TakeOnRules.Line;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TakeOnRulesTest {

    private static final UUID BANK = UUID.randomUUID(), DEBTORS = UUID.randomUUID(), EQUITY = UUID.randomUUID();
    private static final Set<UUID> USABLE = Set.of(BANK, DEBTORS, EQUITY);
    private static final LocalDate GO_LIVE = LocalDate.of(2026, 3, 1), TODAY = LocalDate.of(2026, 11, 23);

    private static BigDecimal n(String v) { return new BigDecimal(v); }
    private static Line dr(UUID a, String v) { return new Line(a, n(v), null); }
    private static Line cr(UUID a, String v) { return new Line(a, null, n(v)); }
    private static List<Line> good() { return List.of(dr(BANK, "1000.00"), dr(DEBTORS, "500"), cr(EQUITY, "1500")); }

    private static String check(List<Line> lines) {
        return TakeOnRules.problem(GO_LIVE, TODAY, lines, USABLE, false, null, null);
    }

    @Test void aBalancedTakeOnIsAccepted() { assertNull(check(good())); }

    @Test void onceOnlyAfterItHasBeenLoaded() {
        String p = TakeOnRules.problem(GO_LIVE, TODAY, good(), USABLE, true, null, null);
        assertTrue(p.contains("already been loaded"));
    }

    @Test void theGoLiveDateIsRequiredAndNotInTheFuture() {
        assertTrue(TakeOnRules.problem(null, TODAY, good(), USABLE, false, null, null).contains("go-live date"));
        assertTrue(TakeOnRules.problem(TODAY.plusDays(1), TODAY, good(), USABLE, false, null, null).contains("future"));
        assertNull(TakeOnRules.problem(TODAY, TODAY, good(), USABLE, false, null, null));
    }

    @Test void aClosedPeriodBlocksTheGoLiveDate() {
        assertTrue(TakeOnRules.problem(GO_LIVE, TODAY, good(), USABLE, false, null, GO_LIVE).contains("closed through"));
        assertNull(TakeOnRules.problem(GO_LIVE, TODAY, good(), USABLE, false, null, GO_LIVE.minusDays(1)));
    }

    @Test void journalsBeforeGoLiveWouldBeCountedTwice() {
        assertTrue(TakeOnRules.problem(GO_LIVE, TODAY, good(), USABLE, false, GO_LIVE.minusDays(1), null).contains("before the go-live"));
        assertNull(TakeOnRules.problem(GO_LIVE, TODAY, good(), USABLE, false, GO_LIVE, null));
    }

    @Test void noLinesIsRefused() {
        assertTrue(check(List.of()).contains("at least one"));
        assertTrue(check(null).contains("at least one"));
    }

    @Test void unbalancedIsRefusedWithTheDifference() {
        String p = check(List.of(dr(BANK, "1000"), cr(EQUITY, "999.99")));
        assertTrue(p.contains("do not balance"));
        assertTrue(p.contains("0.01"));
    }

    @Test void aLineNeedsAnAccountThatIsUsable() {
        assertTrue(check(List.of(new Line(null, n("5"), null), cr(EQUITY, "5"))).contains("no account"));
        assertTrue(check(List.of(dr(UUID.randomUUID(), "5"), cr(EQUITY, "5"))).contains("does not exist"));
    }

    @Test void anAccountMayAppearOnlyOnce() {
        assertTrue(check(List.of(dr(BANK, "5"), dr(BANK, "5"), cr(EQUITY, "10"))).contains("repeats"));
    }

    @Test void aLineIsDebitXorCredit() {
        assertTrue(check(List.of(new Line(BANK, n("5"), n("5")), cr(EQUITY, "0.01"))).contains("both"));
        assertTrue(check(List.of(new Line(BANK, BigDecimal.ZERO, null), cr(EQUITY, "5"))).contains("no amount"));
        assertTrue(check(List.of(new Line(BANK, n("-5"), null), cr(EQUITY, "5"))).contains("negative"));
    }

    @Test void moreThanTwoDecimalsIsRefusedButTrailingZerosAreFine() {
        assertTrue(check(List.of(dr(BANK, "1.001"), cr(EQUITY, "1.001"))).contains("two decimal"));
        assertNull(check(List.of(dr(BANK, "1.0100"), cr(EQUITY, "1.01"))));
    }
}
