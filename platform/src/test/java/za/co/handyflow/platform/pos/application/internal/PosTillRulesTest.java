package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PosTillRulesTest {

    @Test void codesAreTrimmedUpperCasedAndLimited() {
        assertThat(PosTillRules.normaliseCode(" till-1 ")).isEqualTo("TILL-1");
        assertThat(PosTillRules.normaliseCode("A".repeat(20))).hasSize(20);
        assertThat(PosTillRules.normaliseCode("A".repeat(21))).isNull();
        assertThat(PosTillRules.normaliseCode("")).isNull();
        assertThat(PosTillRules.normaliseCode("front desk")).isNull();
        assertThat(PosTillRules.normaliseCode("a_b")).isNull();
        assertThat(PosTillRules.normaliseCode(null)).isNull();
    }

    @Test void namesAreTrimmedAndLimited() {
        assertThat(PosTillRules.normaliseName("  Front counter ")).isEqualTo("Front counter");
        assertThat(PosTillRules.normaliseName("   ")).isNull();
        assertThat(PosTillRules.normaliseName("x".repeat(101))).isNull();
        assertThat(PosTillRules.normaliseName(null)).isNull();
    }

    @Test void severalTillsCanBeTurnedOnOnlyWithNoOpenSessionAndAnActiveTill() {
        assertThat(PosTillRules.cannotTurnOn(0, 1)).isNull();
        assertThat(PosTillRules.cannotTurnOn(1, 1)).contains("Close the open cash session");
        assertThat(PosTillRules.cannotTurnOn(0, 0)).contains("Add at least one till");
    }

    @Test void severalTillsCanBeTurnedOffOnlyWhenNoTillSessionIsOpen() {
        assertThat(PosTillRules.cannotTurnOff(false)).isNull();
        assertThat(PosTillRules.cannotTurnOff(true)).isNotNull();
    }

    @Test void aTillWithAnOpenSessionCannotBeRetired() {
        assertThat(PosTillRules.cannotRetire(false)).isNull();
        assertThat(PosTillRules.cannotRetire(true)).contains("open cash session");
    }

    @Test void theOpenerOrAManagerMayUseASession() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertThat(PosTillRules.mayUseSession(a, a, false)).isTrue();
        assertThat(PosTillRules.mayUseSession(a, b, false)).isFalse();
        assertThat(PosTillRules.mayUseSession(a, b, true)).isTrue();
        assertThat(PosTillRules.mayUseSession(null, b, false)).isFalse();
    }
}
