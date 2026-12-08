package za.co.handyflow.platform.fleet.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.application.internal.FineRules.TripSpan;
import za.co.handyflow.platform.fleet.application.internal.FineRules.Urgency;
import za.co.handyflow.platform.fleet.domain.model.FineStage;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class FineRulesTest {

    private static final Instant AT = Instant.parse("2026-10-01T10:00:00Z");
    private static final LocalDate SERVED = LocalDate.of(2026, 10, 5);
    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 7);
    private static BigDecimal r(String v) { return new BigDecimal(v); }

    @Test
    void theDriverIsWhoeverWasOnATripAtThatMoment() {
        UUID thabo = UUID.randomUUID(), anna = UUID.randomUUID();
        var trips = List.of(new TripSpan(thabo, "Thabo", AT.minusSeconds(7200), AT.plusSeconds(3600)), new TripSpan(anna, "Anna", AT.minusSeconds(600), null));
        assertThat(FineRules.identifyDriver(trips, AT)).hasValueSatisfying(m -> assertThat(m.driverName()).isEqualTo("Anna"));
        assertThat(FineRules.identifyDriver(trips, AT.minusSeconds(3600))).hasValueSatisfying(m -> assertThat(m.driverId()).isEqualTo(thabo));
        assertThat(FineRules.identifyDriver(trips, AT.minusSeconds(90000))).isEmpty();
        assertThat(FineRules.identifyDriver(List.of(new TripSpan(null, "x", AT.minusSeconds(60), null)), AT)).isEmpty();
    }

    @Test
    void thirtyTwoDaysFromServiceThenThirtyTwoFromTheCourtesyLetter() {
        assertThat(FineRules.dueBy(FineStage.INFRINGEMENT_NOTICE, SERVED, null)).isEqualTo(LocalDate.of(2026, 11, 6));
        assertThat(FineRules.dueBy(FineStage.COURTESY_LETTER, SERVED, LocalDate.of(2026, 11, 20))).isEqualTo(LocalDate.of(2026, 12, 22));
        assertThat(FineRules.dueBy(FineStage.ENFORCEMENT_ORDER, SERVED, null)).isNull();
    }

    @Test
    void theDiscountHoldsThroughTheLastDayOnly() {
        assertThat(FineRules.amountDue(FineStage.INFRINGEMENT_NOTICE, r("1000"), r("500"), SERVED, LocalDate.of(2026, 11, 6), BigDecimal.ZERO)).isEqualByComparingTo("500");
        assertThat(FineRules.amountDue(FineStage.INFRINGEMENT_NOTICE, r("1000"), r("500"), SERVED, LocalDate.of(2026, 11, 7), BigDecimal.ZERO)).isEqualByComparingTo("1000");
        assertThat(FineRules.amountDue(FineStage.COURTESY_LETTER, r("1000"), r("500"), SERVED, SERVED, r("100"))).isEqualByComparingTo("1100");
        assertThat(FineRules.amountDue(FineStage.INFRINGEMENT_NOTICE, r("1000"), null, SERVED, SERVED, null)).isEqualByComparingTo("1000");
    }

    @Test
    void urgencyAndWording() {
        LocalDate due = LocalDate.of(2026, 11, 6);
        assertThat(FineRules.urgency(due, due)).isEqualTo(Urgency.LAST_DAY);
        assertThat(FineRules.urgency(due, due.minusDays(5))).isEqualTo(Urgency.SOON);
        assertThat(FineRules.urgency(due, due.minusDays(30))).isEqualTo(Urgency.OK);
        assertThat(FineRules.urgency(due, due.plusDays(2))).isEqualTo(Urgency.PASSED);
        assertThat(FineRules.urgency(null, due)).isEqualTo(Urgency.NONE);
        assertThat(FineRules.when(0)).isEqualTo("last day today");
        assertThat(FineRules.when(1)).isEqualTo("1 day left");
        assertThat(FineRules.when(5)).isEqualTo("5 days left");
        assertThat(FineRules.when(-1)).isEqualTo("passed 1 day ago");
    }

    @Test
    void remindersFall14_7_3_1AndZeroDaysOut() {
        for (long d : new long[]{14, 7, 3, 1, 0}) assertThat(FineRules.alertToday(d)).as("day " + d).isTrue();
        for (long d : new long[]{20, 10, 5, 2, -1}) assertThat(FineRules.alertToday(d)).as("day " + d).isFalse();
    }

    @Test
    void aNewFineNeedsTheBasics() {
        assertThat(FineRules.problem(" ", "Speeding", AT, NOW, r("1000"), null, null, SERVED, TODAY)).contains("notice number");
        assertThat(FineRules.problem("N1", "", AT, NOW, r("1000"), null, null, SERVED, TODAY)).contains("offence");
        assertThat(FineRules.problem("N1", "Speeding", NOW.plusSeconds(3600), NOW, r("1000"), null, null, SERVED, TODAY)).contains("future");
        assertThat(FineRules.problem("N1", "Speeding", AT, NOW, r("0"), null, null, SERVED, TODAY)).contains("fine amount");
        assertThat(FineRules.problem("N1", "Speeding", AT, NOW, r("1000"), r("1200"), null, SERVED, TODAY)).contains("discounted");
        assertThat(FineRules.problem("N1", "Speeding", AT, NOW, r("1000"), null, null, LocalDate.of(2026, 9, 30), TODAY)).contains("before the offence");
        assertThat(FineRules.problem("N1", "Speeding", AT, NOW, r("1000"), null, null, TODAY.plusDays(1), TODAY)).contains("future");
        assertThat(FineRules.problem("N1", "Speeding", AT, NOW, r("1000"), r("500"), null, SERVED, TODAY)).isNull();
    }
}
