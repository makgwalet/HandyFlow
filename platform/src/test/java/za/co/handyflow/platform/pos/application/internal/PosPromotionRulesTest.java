package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PosPromotionRulesTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();
    private static final LocalDate DAY = LocalDate.of(2026, 12, 20);

    private static PosPromotionRules.Promo promo(String name, String pct, String min, boolean all, Set<UUID> items, LocalDate from, LocalDate to) {
        return new PosPromotionRules.Promo(UUID.randomUUID(), name, new BigDecimal(pct), new BigDecimal(min), all, items, from, to);
    }

    @Test void bestPercentageWins() {
        var m = PosPromotionRules.best(List.of(promo("ten", "10", "1", true, Set.of(), DAY, null), promo("twenty", "20", "1", false, Set.of(A), DAY, DAY)), A, BigDecimal.ONE, DAY);
        assertThat(m.name()).isEqualTo("twenty");
    }
    @Test void onlyItsItemsAndOnlyOnItsDays() {
        var p = promo("x", "15", "1", false, Set.of(A), DAY, DAY.plusDays(2));
        assertThat(PosPromotionRules.best(List.of(p), B, BigDecimal.ONE, DAY)).isNull();
        assertThat(PosPromotionRules.best(List.of(p), A, BigDecimal.ONE, DAY.minusDays(1))).isNull();
        assertThat(PosPromotionRules.best(List.of(p), A, BigDecimal.ONE, DAY.plusDays(2))).isNotNull();
        assertThat(PosPromotionRules.best(List.of(p), A, BigDecimal.ONE, DAY.plusDays(3))).isNull();
    }
    @Test void quantityBreak() {
        var p = promo("3+", "10", "3", true, Set.of(), DAY, null);
        assertThat(PosPromotionRules.best(List.of(p), A, new BigDecimal("2"), DAY)).isNull();
        assertThat(PosPromotionRules.best(List.of(p), A, new BigDecimal("3"), DAY)).isNotNull();
    }
    @Test void freeTextLinesGetNone() {
        assertThat(PosPromotionRules.best(List.of(promo("all", "10", "1", true, Set.of(), DAY, null)), null, BigDecimal.ONE, DAY)).isNull();
    }
    @Test void neverStacksWithTheCashiersOwnDiscount() {
        var m = new PosPromotionRules.Match(UUID.randomUUID(), "x", new BigDecimal("10"));
        assertThat(PosPromotionRules.effectivePct(new BigDecimal("5"), m)).isEqualByComparingTo("10");
        assertThat(PosPromotionRules.effectivePct(new BigDecimal("25"), m)).isEqualByComparingTo("25");
        assertThat(PosPromotionRules.effectivePct(null, null)).isNull();
    }
    @Test void laybyCollectionIsNotPricedAgain() {
        assertThat(PosPromotionRules.skipsPromotions("layby-123")).isTrue();
        assertThat(PosPromotionRules.skipsPromotions("till-1")).isFalse();
        assertThat(PosPromotionRules.skipsPromotions(null)).isFalse();
    }
    @Test void savingRules() {
        LocalDate f = DAY;
        assertThat(PosPromotionRules.problem("Sale", new BigDecimal("10"), BigDecimal.ONE, true, 0, f, null)).isNull();
        assertThat(PosPromotionRules.problem(" ", new BigDecimal("10"), BigDecimal.ONE, true, 0, f, null)).contains("name");
        assertThat(PosPromotionRules.problem("S", new BigDecimal("91"), BigDecimal.ONE, true, 0, f, null)).contains("90%");
        assertThat(PosPromotionRules.problem("S", BigDecimal.ZERO, BigDecimal.ONE, true, 0, f, null)).contains("90%");
        assertThat(PosPromotionRules.problem("S", new BigDecimal("10.555"), BigDecimal.ONE, true, 0, f, null)).contains("decimals");
        assertThat(PosPromotionRules.problem("S", new BigDecimal("10"), BigDecimal.ONE, false, 0, f, null)).contains("Choose the items");
        assertThat(PosPromotionRules.problem("S", new BigDecimal("10"), BigDecimal.ONE, true, 0, f, f.minusDays(1))).contains("before");
    }
}
