package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CreRetainerRulesTest {

    @Test @DisplayName("A month can be read from 2026-11 or a full date, and nothing else")
    void parsePeriod() {
        assertThat(CreRetainerRules.parsePeriod("2026-11")).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(CreRetainerRules.parsePeriod("2026-11-15")).isEqualTo(LocalDate.of(2026, 11, 1));
        assertThat(CreRetainerRules.parsePeriod("November")).isNull();
        assertThat(CreRetainerRules.parsePeriod("2026-13")).isNull();
        assertThat(CreRetainerRules.parsePeriod(null)).isNull();
    }

    @Test @DisplayName("A month is closed only once it has ended")
    void closed() {
        LocalDate nov = LocalDate.of(2026, 11, 1);
        assertThat(CreRetainerRules.closed(nov, LocalDate.of(2026, 11, 30))).isFalse();
        assertThat(CreRetainerRules.closed(nov, LocalDate.of(2026, 12, 1))).isTrue();
    }

    @Test @DisplayName("A month is in term from the start month to the end month, both included")
    void inTerm() {
        LocalDate start = LocalDate.of(2026, 3, 20);
        LocalDate end = LocalDate.of(2026, 8, 5);
        assertThat(CreRetainerRules.inTerm(LocalDate.of(2026, 2, 1), start, end)).isFalse();
        assertThat(CreRetainerRules.inTerm(LocalDate.of(2026, 3, 1), start, end)).isTrue();
        assertThat(CreRetainerRules.inTerm(LocalDate.of(2026, 8, 1), start, end)).isTrue();
        assertThat(CreRetainerRules.inTerm(LocalDate.of(2026, 9, 1), start, end)).isFalse();
        assertThat(CreRetainerRules.inTerm(LocalDate.of(2030, 1, 1), start, null)).isTrue();
    }

    @Test @DisplayName("Extra hours are only those beyond the allowance, and none when there is no allowance")
    void overage() {
        assertThat(CreRetainerRules.overageHours(new BigDecimal("10"), new BigDecimal("12.5"))).isEqualByComparingTo("2.5");
        assertThat(CreRetainerRules.overageHours(new BigDecimal("10"), new BigDecimal("8"))).isEqualByComparingTo("0");
        assertThat(CreRetainerRules.overageHours(null, new BigDecimal("80"))).isEqualByComparingTo("0");
    }

    @Test @DisplayName("Extra hours are charged at the overage rate; without a rate they are flagged, not charged")
    void overageAmount() {
        assertThat(CreRetainerRules.overageAmount(new BigDecimal("2.5"), new BigDecimal("600"))).isEqualByComparingTo("1500.00");
        assertThat(CreRetainerRules.overageAmount(new BigDecimal("2.5"), null)).isEqualByComparingTo("0");
        assertThat(CreRetainerRules.overageUnpriced(new BigDecimal("2.5"), null)).isTrue();
        assertThat(CreRetainerRules.overageUnpriced(BigDecimal.ZERO, null)).isFalse();
        assertThat(CreRetainerRules.overageUnpriced(new BigDecimal("2.5"), new BigDecimal("600"))).isFalse();
    }

    @Test @DisplayName("Months run from the start month to this month, oldest first, and stop at the end month")
    void months() {
        LocalDate today = LocalDate.of(2026, 12, 2);
        assertThat(CreRetainerRules.months(LocalDate.of(2026, 10, 15), null, today))
                .containsExactly(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 1));
        assertThat(CreRetainerRules.months(LocalDate.of(2026, 10, 15), LocalDate.of(2026, 11, 10), today))
                .containsExactly(LocalDate.of(2026, 10, 1), LocalDate.of(2026, 11, 1));
    }

    @Test @DisplayName("Only the last 24 months are shown")
    void monthsCapped() {
        List<LocalDate> m = CreRetainerRules.months(LocalDate.of(2020, 1, 1), null, LocalDate.of(2026, 12, 2));
        assertThat(m).hasSize(24);
        assertThat(m.get(23)).isEqualTo(LocalDate.of(2026, 12, 1));
    }

    @Test @DisplayName("State is ended once the end date has passed")
    void state() {
        LocalDate today = LocalDate.of(2026, 12, 2);
        assertThat(CreRetainerRules.state(null, today)).isEqualTo("ACTIVE");
        assertThat(CreRetainerRules.state(LocalDate.of(2026, 12, 2), today)).isEqualTo("ACTIVE");
        assertThat(CreRetainerRules.state(LocalDate.of(2026, 12, 1), today)).isEqualTo("ENDED");
    }

    @Test @DisplayName("Unbilled months are the finished, in-term months with no invoice")
    void unbilled() {
        LocalDate today = LocalDate.of(2026, 12, 2);
        List<LocalDate> u = CreRetainerRules.unbilled(LocalDate.of(2026, 9, 10), null, today, java.util.Set.of(LocalDate.of(2026, 10, 1)));
        assertThat(u).containsExactly(LocalDate.of(2026, 9, 1), LocalDate.of(2026, 11, 1));
    }
}
