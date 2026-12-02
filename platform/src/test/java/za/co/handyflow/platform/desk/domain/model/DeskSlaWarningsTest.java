package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class DeskSlaWarningsTest {

    static final Instant CREATED = Instant.parse("2026-12-07T08:00:00Z");
    static final Instant DUE = Instant.parse("2026-12-07T18:00:00Z"); // 10 hours

    @Test void percentThroughTheWindow() {
        assertThat(DeskSlaWarnings.elapsedPercent(CREATED, DUE, Instant.parse("2026-12-07T08:00:00Z"))).isZero();
        assertThat(DeskSlaWarnings.elapsedPercent(CREATED, DUE, Instant.parse("2026-12-07T13:00:00Z"))).isEqualTo(50);
        assertThat(DeskSlaWarnings.elapsedPercent(CREATED, DUE, Instant.parse("2026-12-07T16:00:00Z"))).isEqualTo(80);
        assertThat(DeskSlaWarnings.elapsedPercent(CREATED, DUE, Instant.parse("2026-12-07T20:00:00Z"))).isEqualTo(120);
    }

    @Test void noUsableWindow() {
        assertThat(DeskSlaWarnings.elapsedPercent(null, DUE, CREATED)).isEqualTo(-1);
        assertThat(DeskSlaWarnings.elapsedPercent(CREATED, null, CREATED)).isEqualTo(-1);
        assertThat(DeskSlaWarnings.elapsedPercent(DUE, CREATED, CREATED)).isEqualTo(-1);
    }

    @Test void warningFiresFromTheRulePercentUntilTheDeadline() {
        assertThat(DeskSlaWarnings.warningDue(79, 80)).isFalse();
        assertThat(DeskSlaWarnings.warningDue(80, 80)).isTrue();
        assertThat(DeskSlaWarnings.warningDue(99, 80)).isTrue();
        assertThat(DeskSlaWarnings.warningDue(100, 80)).isFalse(); // past the deadline is a breach, not a warning
        assertThat(DeskSlaWarnings.warningDue(-1, 80)).isFalse();
    }
}
