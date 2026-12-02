package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencyReportMathTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    @Test
    void ageingBucketsFollowHowLateTheMoneyIs() {
        assertThat(RecAgencyReportMath.ageingBucket(TODAY, TODAY)).isEqualTo("Not yet due");
        assertThat(RecAgencyReportMath.ageingBucket(TODAY.plusDays(5), TODAY)).isEqualTo("Not yet due");
        assertThat(RecAgencyReportMath.ageingBucket(TODAY.minusDays(1), TODAY)).isEqualTo("1-30 days late");
        assertThat(RecAgencyReportMath.ageingBucket(TODAY.minusDays(30), TODAY)).isEqualTo("1-30 days late");
        assertThat(RecAgencyReportMath.ageingBucket(TODAY.minusDays(31), TODAY)).isEqualTo("31-60 days late");
        assertThat(RecAgencyReportMath.ageingBucket(TODAY.minusDays(61), TODAY)).isEqualTo("61-90 days late");
        assertThat(RecAgencyReportMath.ageingBucket(TODAY.minusDays(91), TODAY)).isEqualTo("Over 90 days late");
        assertThat(RecAgencyReportMath.ageingBucket(null, TODAY)).isEqualTo("Not yet due");
    }

    @Test
    void everyBucketIsListed() {
        assertThat(RecAgencyReportMath.AGEING_BUCKETS).hasSize(5).contains(RecAgencyReportMath.ageingBucket(TODAY.minusDays(200), TODAY));
    }

    @Test
    void withinIncludesTodayAndTheLastDayButNotThePastOrBeyond() {
        assertThat(RecAgencyReportMath.within(TODAY, TODAY, 14)).isTrue();
        assertThat(RecAgencyReportMath.within(TODAY.plusDays(14), TODAY, 14)).isTrue();
        assertThat(RecAgencyReportMath.within(TODAY.plusDays(15), TODAY, 14)).isFalse();
        assertThat(RecAgencyReportMath.within(TODAY.minusDays(1), TODAY, 14)).isFalse();
        assertThat(RecAgencyReportMath.within(null, TODAY, 14)).isFalse();
    }

    @Test
    void percentRoundsToOneDecimalAndSurvivesZero() {
        assertThat(RecAgencyReportMath.percent(1, 3)).isEqualTo(33.3);
        assertThat(RecAgencyReportMath.percent(2, 3)).isEqualTo(66.7);
        assertThat(RecAgencyReportMath.percent(5, 0)).isZero();
    }

    @Test
    void daysBetweenIsNeverNegative() {
        assertThat(RecAgencyReportMath.daysBetween(TODAY, TODAY.plusDays(4))).isEqualTo(4);
        assertThat(RecAgencyReportMath.daysBetween(TODAY.plusDays(4), TODAY)).isZero();
        assertThat(RecAgencyReportMath.daysBetween(null, TODAY)).isZero();
    }

    @Test
    void overdueNeedsASentInvoiceWithMoneyOwedPastItsDueDate() {
        BigDecimal owed = new BigDecimal("100.00");
        assertThat(RecAgencyReportMath.isOverdue("SENT", owed, TODAY.minusDays(1), TODAY)).isTrue();
        assertThat(RecAgencyReportMath.isOverdue("PARTIAL", owed, TODAY.minusDays(1), TODAY)).isTrue();
        assertThat(RecAgencyReportMath.isOverdue("SENT", owed, TODAY, TODAY)).isFalse();
        assertThat(RecAgencyReportMath.isOverdue("DRAFT", owed, TODAY.minusDays(9), TODAY)).isFalse();
        assertThat(RecAgencyReportMath.isOverdue("PAID", BigDecimal.ZERO, TODAY.minusDays(9), TODAY)).isFalse();
        assertThat(RecAgencyReportMath.isOverdue("CREDITED", owed, TODAY.minusDays(9), TODAY)).isFalse();
        assertThat(RecAgencyReportMath.isOverdue("SENT", BigDecimal.ZERO, TODAY.minusDays(9), TODAY)).isFalse();
    }
}
