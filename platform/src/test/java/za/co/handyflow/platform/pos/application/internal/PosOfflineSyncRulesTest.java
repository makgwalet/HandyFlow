package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.application.internal.PosOfflineSyncRules.Facts;
import za.co.handyflow.platform.pos.application.internal.PosOfflineSyncRules.Line;
import za.co.handyflow.platform.pos.application.internal.PosOfflineSyncRules.Outcome;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PosOfflineSyncRulesTest {

    private static final Instant NOW = Instant.parse("2026-12-17T12:00:00Z");
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static Line line(String qty, String price, String disc, String current, boolean sellable) {
        return new Line(UUID.randomUUID(), d(qty), d(price), disc == null ? null : d(disc), current == null ? null : d(current), sellable);
    }
    private static Line ok() { return line("2", "50.00", null, "50.00", true); }

    private static Facts good() { return base(List.of(ok())); }
    private static Facts base(List<Line> lines) {
        return new Facts(true, true, false, false, "sale-0001-abcd", "CASH", false, false, lines, null, null, null, NOW.minusSeconds(3600), NOW, false);
    }
    private static Facts with(Facts f, java.util.function.UnaryOperator<Facts> x) { return x.apply(f); }

    @Test void aCleanCashSaleIsAccepted() {
        var v = PosOfflineSyncRules.judge(good());
        assertThat(v.outcome()).isEqualTo(Outcome.ACCEPTED);
        assertThat(v.reason()).isNull();
    }

    @Test void offlineOffUnknownAndRevokedTillsAreRefused() {
        var g = good();
        assertThat(PosOfflineSyncRules.judge(new Facts(false, true, false, false, g.clientTransactionId(), "CASH", false, false, g.lines(), null, null, null, g.soldAt(), NOW, false)).outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(PosOfflineSyncRules.judge(new Facts(true, false, false, false, g.clientTransactionId(), "CASH", false, false, g.lines(), null, null, null, g.soldAt(), NOW, false)).reason()).contains("not registered");
        assertThat(PosOfflineSyncRules.judge(new Facts(true, true, true, false, g.clientTransactionId(), "CASH", false, false, g.lines(), null, null, null, g.soldAt(), NOW, false)).reason()).contains("revoked");
    }

    @Test void aRevokedTillIsRefusedEvenForASaleAlreadySeen() {
        var g = good();
        var v = PosOfflineSyncRules.judge(new Facts(true, true, true, true, g.clientTransactionId(), "CASH", false, false, g.lines(), null, null, null, g.soldAt(), NOW, false));
        assertThat(v.outcome()).isEqualTo(Outcome.REJECTED);
    }

    @Test void aSaleAlreadySeenIsADuplicateAndNothingElseIsJudged() {
        var g = good();
        var v = PosOfflineSyncRules.judge(new Facts(true, true, false, true, g.clientTransactionId(), "CARD", true, true, List.of(), null, null, null, null, NOW, true));
        assertThat(v.outcome()).isEqualTo(Outcome.DUPLICATE);
    }

    @Test void aMissingOrBadSaleIdIsRefused() {
        var g = good();
        for (String id : new String[]{null, "", " ", "short", "has space in it!"}) {
            var v = PosOfflineSyncRules.judge(new Facts(true, true, false, false, id, "CASH", false, false, g.lines(), null, null, null, g.soldAt(), NOW, false));
            assertThat(v.outcome()).as(String.valueOf(id)).isEqualTo(Outcome.REJECTED);
        }
    }

    @Test void aSaleWithNoItemsNoQuantityOrNoPriceIsRefused() {
        assertThat(PosOfflineSyncRules.judge(base(List.of())).outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(PosOfflineSyncRules.judge(base(List.of(line("0", "5", null, "5", true)))).reason()).contains("quantity");
        assertThat(PosOfflineSyncRules.judge(base(List.of(new Line(UUID.randomUUID(), d("1"), null, null, d("5"), true)))).reason()).contains("price");
        assertThat(PosOfflineSyncRules.judge(base(List.of(line("1", "5", "101", "5", true)))).outcome()).isEqualTo(Outcome.REJECTED);
    }

    @Test void onlyPlainCashWithNoCustomerOrSplitIsAllowed() {
        var g = good();
        for (String m : new String[]{"CARD", "EFT", "ACCOUNT", "SPLIT", "VOUCHER", null}) {
            var v = PosOfflineSyncRules.judge(new Facts(true, true, false, false, g.clientTransactionId(), m, false, false, g.lines(), null, null, null, g.soldAt(), NOW, false));
            assertThat(v.outcome()).as(String.valueOf(m)).isEqualTo(Outcome.REJECTED);
        }
        assertThat(PosOfflineSyncRules.judge(new Facts(true, true, false, false, g.clientTransactionId(), "CASH", true, false, g.lines(), null, null, null, g.soldAt(), NOW, false)).outcome()).isEqualTo(Outcome.REJECTED);
        assertThat(PosOfflineSyncRules.judge(new Facts(true, true, false, false, g.clientTransactionId(), "CASH", false, true, g.lines(), null, null, null, g.soldAt(), NOW, false)).outcome()).isEqualTo(Outcome.REJECTED);
    }

    @Test void aClosedOrDifferentShiftADiscountOrAGoneItemIsAnExceptionNotARefusal() {
        var g = good();
        var closed = PosOfflineSyncRules.judge(new Facts(true, true, false, false, g.clientTransactionId(), "CASH", false, false, g.lines(), null, null, null, g.soldAt(), NOW, true));
        assertThat(closed.outcome()).isEqualTo(Outcome.EXCEPTION);
        assertThat(closed.reason()).contains("shift");
        assertThat(PosOfflineSyncRules.judge(base(List.of(line("1", "50", "10", "50", true)))).outcome()).isEqualTo(Outcome.EXCEPTION);
        var gone = PosOfflineSyncRules.judge(base(List.of(line("1", "50", null, null, false))));
        assertThat(gone.outcome()).isEqualTo(Outcome.EXCEPTION);
        assertThat(gone.reason()).contains("no longer for sale");
    }

    @Test void thePriceCheckRunsOnlyWhenTheOwnerSetATolerance() {
        var lines = List.of(line("1", "50.00", null, "60.00", true));
        assertThat(PosOfflineSyncRules.judge(base(lines)).outcome()).isEqualTo(Outcome.ACCEPTED);
        var g = base(lines);
        var tight = new Facts(true, true, false, false, g.clientTransactionId(), "CASH", false, false, lines, null, d("5"), null, g.soldAt(), NOW, false);
        assertThat(PosOfflineSyncRules.judge(tight).outcome()).isEqualTo(Outcome.EXCEPTION);
        var loose = new Facts(true, true, false, false, g.clientTransactionId(), "CASH", false, false, lines, null, d("20"), null, g.soldAt(), NOW, false);
        assertThat(PosOfflineSyncRules.judge(loose).outcome()).isEqualTo(Outcome.ACCEPTED);
    }

    @Test void priceToleranceIsAPercentageOfTodaysPriceAndEdgesPass() {
        assertThat(PosOfflineSyncRules.priceDiffers(d("95.00"), d("100.00"), d("5"))).isFalse();
        assertThat(PosOfflineSyncRules.priceDiffers(d("94.99"), d("100.00"), d("5"))).isTrue();
        assertThat(PosOfflineSyncRules.priceDiffers(d("105.00"), d("100.00"), d("5"))).isFalse();
        assertThat(PosOfflineSyncRules.priceDiffers(d("105.01"), d("100.00"), d("5"))).isTrue();
        assertThat(PosOfflineSyncRules.priceDiffers(d("10"), null, d("5"))).isTrue();
    }

    @Test void theOneSaleLimitIsCheckedWhenSetAndEqualPasses() {
        var lines = List.of(line("2", "50.00", null, "50.00", true));
        var g = base(lines);
        var over = new Facts(true, true, false, false, g.clientTransactionId(), "CASH", false, false, lines, d("99.99"), null, null, g.soldAt(), NOW, false);
        var eq = new Facts(true, true, false, false, g.clientTransactionId(), "CASH", false, false, lines, d("100.00"), null, null, g.soldAt(), NOW, false);
        assertThat(PosOfflineSyncRules.judge(over).outcome()).isEqualTo(Outcome.EXCEPTION);
        assertThat(PosOfflineSyncRules.judge(eq).outcome()).isEqualTo(Outcome.ACCEPTED);
    }

    @Test void aSaleDatedInTheFutureBeyondTheClockLimitIsAnExceptionButALongOfflineSpellIsNot() {
        var g = good();
        var future = new Facts(true, true, false, false, g.clientTransactionId(), "CASH", false, false, g.lines(), null, null, 10, NOW.plusSeconds(11 * 60), NOW, false);
        var within = new Facts(true, true, false, false, g.clientTransactionId(), "CASH", false, false, g.lines(), null, null, 10, NOW.plusSeconds(10 * 60), NOW, false);
        var longAgo = new Facts(true, true, false, false, g.clientTransactionId(), "CASH", false, false, g.lines(), null, null, 10, NOW.minusSeconds(3 * 86400), NOW, false);
        assertThat(PosOfflineSyncRules.judge(future).outcome()).isEqualTo(Outcome.EXCEPTION);
        assertThat(PosOfflineSyncRules.judge(within).outcome()).isEqualTo(Outcome.ACCEPTED);
        assertThat(PosOfflineSyncRules.judge(longAgo).outcome()).isEqualTo(Outcome.ACCEPTED);
    }

    @Test void everyReasonIsGivenWhenSeveralApply() {
        var g = good();
        var lines = List.of(line("1", "50", "10", null, false));
        var v = PosOfflineSyncRules.judge(new Facts(true, true, false, false, g.clientTransactionId(), "CASH", false, false, lines, null, null, null, g.soldAt(), NOW, true));
        assertThat(v.outcome()).isEqualTo(Outcome.EXCEPTION);
        assertThat(v.reason()).contains("shift").contains("discount").contains("no longer for sale");
    }

    @Test void totalIsQuantityTimesPriceLessLineDiscountToTheCent() {
        assertThat(PosOfflineSyncRules.total(List.of(line("3", "9.99", null, null, true)))).isEqualByComparingTo("29.97");
        assertThat(PosOfflineSyncRules.total(List.of(line("1", "100.00", "12.5", null, true), line("2", "1.00", null, null, true)))).isEqualByComparingTo("89.50");
    }
}
