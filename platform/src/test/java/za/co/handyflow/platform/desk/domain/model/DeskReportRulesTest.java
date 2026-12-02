package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DeskReportRulesTest {

    static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    @Test
    void theDefaultPeriodIsTheLastThirtyDaysIncludingToday() {
        assertThat(DeskReportRules.defaultFrom(TODAY)).isEqualTo(LocalDate.of(2026, 11, 3));
        assertThat(DeskReportRules.days(LocalDate.of(2026, 11, 3), TODAY)).isEqualTo(30);
    }

    @Test
    void badPeriodsAreRefused() {
        assertThat(DeskReportRules.periodProblem(null, TODAY, TODAY)).isNotNull();
        assertThat(DeskReportRules.periodProblem(TODAY, TODAY.minusDays(1), TODAY)).contains("before");
        assertThat(DeskReportRules.periodProblem(TODAY, TODAY.plusDays(1), TODAY)).contains("future");
        assertThat(DeskReportRules.periodProblem(TODAY.minusDays(400), TODAY, TODAY)).contains("366");
        assertThat(DeskReportRules.periodProblem(TODAY, TODAY, TODAY)).isNull();
        assertThat(DeskReportRules.periodProblem(TODAY.minusDays(365), TODAY, TODAY)).isNull();
    }

    @Test
    void openTicketsFallIntoAgeingBuckets() {
        assertThat(DeskReportRules.ageingBucket(0)).isEqualTo("0-1 days");
        assertThat(DeskReportRules.ageingBucket(1)).isEqualTo("0-1 days");
        assertThat(DeskReportRules.ageingBucket(2)).isEqualTo("2-7 days");
        assertThat(DeskReportRules.ageingBucket(7)).isEqualTo("2-7 days");
        assertThat(DeskReportRules.ageingBucket(30)).isEqualTo("8-30 days");
        assertThat(DeskReportRules.ageingBucket(31)).isEqualTo("Over 30 days");
        assertThat(DeskReportRules.ageingBuckets()).hasSize(4);
    }

    @Test
    void percentIsNullWhenThereIsNothingToMeasure() {
        assertThat(DeskReportRules.percent(0, 0)).isNull();
        assertThat(DeskReportRules.percent(1, 3)).isEqualTo(33);
        assertThat(DeskReportRules.percent(2, 3)).isEqualTo(67);
        assertThat(DeskReportRules.percent(5, 5)).isEqualTo(100);
    }

    @Test
    void daysWithNothingCountAsZero() {
        LocalDate from = LocalDate.of(2026, 12, 1);
        List<Long> out = DeskReportRules.fillDays(from, from.plusDays(2), Map.of(from.plusDays(1), 4L));
        assertThat(out).containsExactly(0L, 4L, 0L);
    }

    @Test
    void hoursAreRoundedToOneDecimal() {
        assertThat(DeskReportRules.hours(null)).isNull();
        assertThat(DeskReportRules.hours(2.349)).isEqualTo(2.3);
        assertThat(DeskReportRules.hours(2.35)).isEqualTo(2.4);
    }

    @Test
    void csvCellsAreQuotedAndFormulasDefused() {
        assertThat(DeskReportRules.csvCell(null)).isEmpty();
        assertThat(DeskReportRules.csvCell("plain")).isEqualTo("plain");
        assertThat(DeskReportRules.csvCell("a,b")).isEqualTo("\"a,b\"");
        assertThat(DeskReportRules.csvCell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(DeskReportRules.csvCell("=HYPERLINK(\"x\")")).startsWith("\"'=");
        assertThat(DeskReportRules.csvCell("+1")).isEqualTo("'+1");
        assertThat(DeskReportRules.csvCell("-5")).isEqualTo("'-5");
        assertThat(DeskReportRules.csvCell("@cmd")).isEqualTo("'@cmd");
        assertThat(DeskReportRules.csvCell("line1\nline2")).isEqualTo("line1 line2");
        assertThat(DeskReportRules.csvRow(List.of("a", "b,c", ""))).isEqualTo("a,\"b,c\",");
    }
}
