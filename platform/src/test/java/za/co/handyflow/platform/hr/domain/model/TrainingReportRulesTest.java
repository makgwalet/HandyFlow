package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.TrainingReportRules.Entry;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** All names and figures are made up. */
class TrainingReportRulesTest {

    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();
    private static BigDecimal d(String v) { return new BigDecimal(v); }
    private static EquityRules.Person person(String level, String gender, String race) { return new EquityRules.Person(level, gender, race, "South African", false); }
    private static Entry e(UUID id, String no, EquityRules.Person p, String course, String hours, String cost, int n) {
        return new Entry(id, no, "Pat " + no, p, course, "Course " + course, LocalDate.of(2026, 5, 4), hours == null ? null : d(hours), cost == null ? null : d(cost), n, "COMPLETED");
    }

    @Test
    void aPersonOnTwoCoursesIsOnePersonAndTwoEvents() {
        var r = TrainingReportRules.build(List.of(e(A, "E1", person("SEMI_SKILLED", "F", "AFRICAN"), "C1", "8", "300", 3),
                e(A, "E1", person("SEMI_SKILLED", "F", "AFRICAN"), "C2", "4", null, 1), e(B, "E2", person("TOP_MANAGEMENT", "M", "WHITE"), "C1", "8", "300", 3)));
        assertThat(r.people() == 2).isTrue();
        assertThat(r.events() == 3).isTrue();
        var semi = r.peopleGrid().stream().filter(x -> x.level().equals("SEMI_SKILLED")).findFirst().orElseThrow();
        assertThat(semi.total() == 1 && semi.counts().get("AFRICAN_FEMALE") == 1).isTrue();
        var semiEvents = r.eventsGrid().stream().filter(x -> x.level().equals("SEMI_SKILLED")).findFirst().orElseThrow();
        assertThat(semiEvents.total() == 2).isTrue();
        assertThat(r.peopleGrid().get(r.peopleGrid().size() - 1).total() == 2).isTrue();
        assertThat(r.eventsGrid().get(r.eventsGrid().size() - 1).total() == 3).isTrue();
    }

    @Test
    void costIsOnlyWhatWasRecordedSharedEquallyAndRoundedToTheCent() {
        assertThat(TrainingReportRules.share(d("100"), 3).compareTo(d("33.33")) == 0).isTrue();
        assertThat(TrainingReportRules.share(d("100"), 8).compareTo(d("12.50")) == 0).isTrue();
        assertThat(TrainingReportRules.share(d("0.05"), 2).compareTo(d("0.03")) == 0).isTrue();
        assertThat(TrainingReportRules.share(null, 3) == null).isTrue();
        assertThat(TrainingReportRules.share(d("100"), 0) == null).isTrue();
        assertThat(TrainingReportRules.share(d("100"), 1).compareTo(d("100.00")) == 0).isTrue();
        var r = TrainingReportRules.build(List.of(e(A, "E1", person(null, "F", "AFRICAN"), "C1", "8", "300", 3), e(B, "E2", person(null, "M", "AFRICAN"), "C2", "2", null, 1)));
        assertThat(r.totalCost().compareTo(d("100.00")) == 0).isTrue();
        assertThat(r.withoutCost() == 1).isTrue();
        assertThat(r.lines().get(1).cost() == null).isTrue();
        var three = TrainingReportRules.build(List.of(e(A, "E1", person(null, "F", "AFRICAN"), "C1", "1", "10", 1), e(B, "E2", person(null, "M", "AFRICAN"), "C1", "1", "10", 1),
                e(C, "E3", person(null, "M", "AFRICAN"), "C1", "1", null, 1)));
        assertThat(three.withoutCost() == 1).isTrue();
    }

    @Test
    void hoursAddUpAndALineWithNoDurationAddsNone() {
        var r = TrainingReportRules.build(List.of(e(A, "E1", person(null, "F", "AFRICAN"), "C1", "8.5", null, 1), e(B, "E2", person(null, "M", "AFRICAN"), "C1", null, null, 1),
                e(C, "E3", person(null, "M", "AFRICAN"), "C1", "1.25", null, 1)));
        assertThat(r.totalHours().compareTo(d("9.75")) == 0).isTrue();
        assertThat(r.withoutHours() == 1).isTrue();
        assertThat(r.courses().size() == 1).isTrue();
        assertThat(r.courses().get(0).people() == 3).isTrue();
        assertThat(r.courses().get(0).hours().compareTo(d("9.75")) == 0).isTrue();
    }

    @Test
    void aPersonOnTheSameCourseTwiceIsOnePersonOnThatCourseAndLevel() {
        var r = TrainingReportRules.build(List.of(e(A, "E1", person("SEMI_SKILLED", "F", "AFRICAN"), "C1", "1", null, 1), e(A, "E1", person("SEMI_SKILLED", "F", "AFRICAN"), "C1", "1", null, 1),
                e(B, "E2", person("SEMI_SKILLED", "M", "AFRICAN"), "C1", "1", null, 1)));
        assertThat(r.courses().get(0).people() == 2).isTrue();
        assertThat(r.levels().get(0).people() == 2 && r.levels().get(0).events() == 3).isTrue();
    }

    @Test
    void levelTotalsFollowTheLevelOrderAndPutUnsetLast() {
        var r = TrainingReportRules.build(List.of(e(A, "E1", person(null, "F", "AFRICAN"), "C1", "1", null, 1), e(B, "E2", person("TOP_MANAGEMENT", "M", "WHITE"), "C1", "2", null, 1),
                e(C, "E3", person("NOT_A_LEVEL", "M", "WHITE"), "C1", "4", null, 1)));
        assertThat(r.levels().size() == 2).isTrue();
        assertThat(r.levels().get(0).level()).isEqualTo("TOP_MANAGEMENT");
        assertThat(r.levels().get(1).level()).isEqualTo("NOT_SET");
        assertThat(r.levels().get(1).people() == 2).isTrue();
        assertThat(r.levels().get(1).hours().compareTo(d("5.00")) == 0).isTrue();
    }

    @Test
    void foreignNationalsAndUnrecordedGenderGoToTheirOwnColumns() {
        var foreign = new EquityRules.Person("SEMI_SKILLED", "M", "AFRICAN", "Zimbabwean", false);
        var r = TrainingReportRules.build(List.of(e(A, "E1", foreign, "C1", "1", null, 1), e(B, "E2", person("SEMI_SKILLED", null, "AFRICAN"), "C1", "1", null, 1)));
        var total = r.peopleGrid().get(r.peopleGrid().size() - 1);
        assertThat(total.counts().get("FOREIGN_MALE") == 1).isTrue();
        assertThat(total.counts().get("NOT_RECORDED") == 1).isTrue();
    }

    @Test
    void anEmptyPeriodGivesAnEmptyWorksheet() {
        var r = TrainingReportRules.build(List.of());
        assertThat(r.people() == 0 && r.events() == 0).isTrue();
        assertThat(r.totalHours().signum() == 0 && r.totalCost().signum() == 0).isTrue();
        assertThat(r.levels().isEmpty() && r.lines().isEmpty()).isTrue();
    }

    @Test
    void theFileNeutralisesFormulasAndHasATotalRow() {
        var bad = new Entry(A, "=E1", "=HYPERLINK(\"x\")", person("SEMI_SKILLED", "F", "AFRICAN"), "C1", "@Course", LocalDate.of(2026, 5, 4), d("8"), d("300"), 3, "COMPLETED");
        var r = TrainingReportRules.build(List.of(bad));
        String csv = TrainingReportRules.csv(r, LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31));
        assertThat(csv.startsWith("﻿Employee number,Name,Occupational level,Gender,Race")).isTrue();
        assertThat(csv.contains(",=E1,") || csv.startsWith("﻿Employee number,Name,Occupational level,Gender,Race,Course code,Course,Date,Hours,Cost share,Result\r\n=")).isFalse();
        assertThat(csv.contains("\r\n=")).isFalse();
        assertThat(csv.contains("Total 2026-04-01 to 2027-03-31,1 people,,,,,,1 sessions,8.00,100.00,")).isTrue();
        assertThat(TrainingReportRules.filename(LocalDate.of(2026, 4, 1), LocalDate.of(2027, 3, 31))).isEqualTo("Training-report-2026-04-01-to-2027-03-31.csv");
    }
}
