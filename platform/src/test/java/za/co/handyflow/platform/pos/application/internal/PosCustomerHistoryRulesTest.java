package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PosCustomerHistoryRulesTest {

    @Test void pageSizeIsKeptBetweenOneAndFifty() {
        assertThat(PosCustomerHistoryRules.size(null)).isEqualTo(20);
        assertThat(PosCustomerHistoryRules.size(0)).isEqualTo(20);
        assertThat(PosCustomerHistoryRules.size(-5)).isEqualTo(20);
        assertThat(PosCustomerHistoryRules.size(7)).isEqualTo(7);
        assertThat(PosCustomerHistoryRules.size(500)).isEqualTo(50);
        assertThat(PosCustomerHistoryRules.page(null)).isZero();
        assertThat(PosCustomerHistoryRules.page(-1)).isZero();
        assertThat(PosCustomerHistoryRules.page(3)).isEqualTo(3);
    }

    @Test void netIsSalesLessRefundsAndCopesWithNothing() {
        assertThat(PosCustomerHistoryRules.net(new BigDecimal("500.00"), new BigDecimal("115.50"))).isEqualByComparingTo("384.50");
        assertThat(PosCustomerHistoryRules.net(null, null)).isEqualByComparingTo("0");
        assertThat(PosCustomerHistoryRules.net(null, new BigDecimal("10"))).isEqualByComparingTo("-10");
    }

    @Test void itemSummaryListsThreeThenCountsTheRest() {
        assertThat(PosCustomerHistoryRules.itemSummary(List.of("A"))).isEqualTo("A");
        assertThat(PosCustomerHistoryRules.itemSummary(List.of("A", "B", "C"))).isEqualTo("A, B, C");
        assertThat(PosCustomerHistoryRules.itemSummary(List.of("A", "B", "C", "D", "E"))).isEqualTo("A, B, C +2 more");
    }

    @Test void itemSummarySkipsBlanksAndRepeats() {
        assertThat(PosCustomerHistoryRules.itemSummary(Arrays.asList("A", " ", null, "A ", "B"))).isEqualTo("A, B");
        assertThat(PosCustomerHistoryRules.itemSummary(null)).isEmpty();
        assertThat(PosCustomerHistoryRules.itemSummary(List.of())).isEmpty();
    }

    @Test void aRowWithAnOriginalTransactionIsARefund() {
        assertThat(PosCustomerHistoryRules.kind(null)).isEqualTo("SALE");
        assertThat(PosCustomerHistoryRules.kind(UUID.randomUUID())).isEqualTo("REFUND");
    }
}
