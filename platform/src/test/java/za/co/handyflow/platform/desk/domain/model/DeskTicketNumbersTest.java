package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeskTicketNumbersTest {

    @Test void formatsPrefixYearAndSixDigitSequence() {
        assertThat(DeskTicketNumbers.format("HD", 2026, 123)).isEqualTo("HD-2026-000123");
        assertThat(DeskTicketNumbers.format("sup", 2027, 1)).isEqualTo("SUP-2027-000001");
    }

    @Test void growsPastSixDigitsInsteadOfWrapping() {
        assertThat(DeskTicketNumbers.format("HD", 2026, 1234567)).isEqualTo("HD-2026-1234567");
    }

    @Test void prefixMustBeTwoToSixLetters() {
        assertThat(DeskTicketNumbers.cleanPrefix(" hd ")).isEqualTo("HD");
        assertThat(DeskTicketNumbers.cleanPrefix("H")).isNull();
        assertThat(DeskTicketNumbers.cleanPrefix("TOOLONGX")).isNull();
        assertThat(DeskTicketNumbers.cleanPrefix("H1")).isNull();
        assertThat(DeskTicketNumbers.cleanPrefix(null)).isNull();
        assertThat(DeskTicketNumbers.prefixProblem("HD")).isNull();
        assertThat(DeskTicketNumbers.prefixProblem("1")).isNotNull();
    }

    @Test void refusesBadInput() {
        assertThatThrownBy(() -> DeskTicketNumbers.format("HD", 2026, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DeskTicketNumbers.format("H", 2026, 1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void tellsCurrentFormatFromLegacyNumbers() {
        assertThat(DeskTicketNumbers.isCurrentFormat("HD-2026-000123")).isTrue();
        assertThat(DeskTicketNumbers.isCurrentFormat("TKT-0001")).isFalse();
        assertThat(DeskTicketNumbers.isCurrentFormat(null)).isFalse();
    }
}
