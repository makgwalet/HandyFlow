package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class CreScopeRulesTest {

    @Test @DisplayName("a round is over the allowance only when an allowance exists and the round is beyond it")
    void overAllowance() {
        assertThat(CreScopeRules.overAllowance(null, 99)).isFalse();
        assertThat(CreScopeRules.overAllowance(2, 2)).isFalse();
        assertThat(CreScopeRules.overAllowance(2, 3)).isTrue();
        assertThat(CreScopeRules.overAllowance(0, 1)).isTrue();
    }

    @Test @DisplayName("remaining rounds never go below zero, and are null with no allowance")
    void remaining() {
        assertThat(CreScopeRules.remaining(null, 3)).isNull();
        assertThat(CreScopeRules.remaining(3, 1)).isEqualTo(2);
        assertThat(CreScopeRules.remaining(3, 5)).isZero();
    }

    @Test @DisplayName("only a proposed change can be decided")
    void decidable() {
        assertThat(CreScopeRules.decidable("PROPOSED")).isTrue();
        assertThat(CreScopeRules.decidable("APPROVED")).isFalse();
        assertThat(CreScopeRules.decidable("REJECTED")).isFalse();
        assertThat(CreScopeRules.decidable("WITHDRAWN")).isFalse();
    }

    @Test @DisplayName("scope changes are open until the job is delivered, invoiced or cancelled")
    void open() {
        assertThat(CreScopeRules.open("IN_REVISION")).isTrue();
        assertThat(CreScopeRules.open("APPROVED")).isTrue();
        assertThat(CreScopeRules.open("DELIVERED")).isFalse();
        assertThat(CreScopeRules.open("INVOICED")).isFalse();
        assertThat(CreScopeRules.open("CANCELLED")).isFalse();
    }

    @Test @DisplayName("revenue is the quote plus approved extras; null when there is neither")
    void revenue() {
        assertThat(CreScopeRules.revenue(null, BigDecimal.ZERO)).isNull();
        assertThat(CreScopeRules.revenue(null, null)).isNull();
        assertThat(CreScopeRules.revenue(new BigDecimal("1000"), null)).isEqualByComparingTo("1000");
        assertThat(CreScopeRules.revenue(new BigDecimal("1000"), new BigDecimal("250"))).isEqualByComparingTo("1250");
        assertThat(CreScopeRules.revenue(null, new BigDecimal("250"))).isEqualByComparingTo("250");
    }
}
