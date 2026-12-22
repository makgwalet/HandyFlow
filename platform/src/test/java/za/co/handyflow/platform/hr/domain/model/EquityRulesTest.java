package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The Employment Equity workforce profile (audit 3.14). Every person is counted once. */
class EquityRulesTest {

    private static EquityRules.Person p(String level, String gender, String race, String nationality, boolean disability) {
        return new EquityRules.Person(level, gender, race, nationality, disability);
    }

    private static EquityRules.Row row(List<EquityRules.Row> rows, String level) {
        return rows.stream().filter(r -> r.level().equals(level)).findFirst().orElseThrow();
    }

    @Test
    void peopleLandInTheirLevelGenderAndRaceColumn() {
        var rows = EquityRules.profile(List.of(
                p("TOP_MANAGEMENT", "MALE", "WHITE", "South African", false),
                p("TOP_MANAGEMENT", "FEMALE", "AFRICAN", "South African", true),
                p("UNSKILLED", "female", "coloured", null, false)));
        assertThat(row(rows, "TOP_MANAGEMENT").counts().get("WHITE_MALE") == 1).isTrue();
        assertThat(row(rows, "TOP_MANAGEMENT").counts().get("AFRICAN_FEMALE") == 1).isTrue();
        assertThat(row(rows, "TOP_MANAGEMENT").disabled() == 1).isTrue();
        assertThat(row(rows, "UNSKILLED").counts().get("COLOURED_FEMALE") == 1).isTrue();
    }

    @Test
    void foreignNationalsAreCountedSeparatelyWhateverTheirRace() {
        var rows = EquityRules.profile(List.of(p("SEMI_SKILLED", "MALE", "AFRICAN", "Zimbabwean", false), p("SEMI_SKILLED", "FEMALE", null, "Kenyan", false)));
        assertThat(row(rows, "SEMI_SKILLED").counts().get("FOREIGN_MALE") == 1).isTrue();
        assertThat(row(rows, "SEMI_SKILLED").counts().get("FOREIGN_FEMALE") == 1).isTrue();
        assertThat(row(rows, "SEMI_SKILLED").counts().get("AFRICAN_MALE") == 0).isTrue();
        assertThat(EquityRules.column(p(null, "MALE", "WHITE", "RSA", false)).equals("WHITE_MALE")).isTrue();
    }

    @Test
    void missingGenderOrRaceGoesToNotRecordedAndNobodyIsLost() {
        var rows = EquityRules.profile(List.of(p("SENIOR_MANAGEMENT", null, "WHITE", "South African", false),
                p("SENIOR_MANAGEMENT", "MALE", null, "South African", false), p("SENIOR_MANAGEMENT", "MALE", "OTHER", "South African", false)));
        assertThat(row(rows, "SENIOR_MANAGEMENT").counts().get("NOT_RECORDED") == 3).isTrue();
        assertThat(row(rows, "SENIOR_MANAGEMENT").total() == 3).isTrue();
    }

    @Test
    void peopleWithoutALevelAreShownAndTheTotalAddsUp() {
        var people = List.of(p(null, "MALE", "WHITE", null, false), p("BOGUS", "FEMALE", "WHITE", null, true), p("TEMPORARY", "MALE", "INDIAN", null, false));
        var rows = EquityRules.profile(people);
        assertThat(row(rows, EquityRules.NOT_SET).total() == 2).isTrue();
        assertThat(row(rows, "TOTAL").total() == 3).isTrue();
        assertThat(row(rows, "TOTAL").disabled() == 1).isTrue();
        assertThat(row(rows, "TOTAL").counts().values().stream().mapToInt(Integer::intValue).sum() == 3).isTrue();
        assertThat(rows.size() == EquityRules.LEVELS.size() + 2).isTrue();
        assertThat(rows.get(rows.size() - 1).level().equals("TOTAL")).isTrue();
    }

    @Test
    void anEmptyWorkforceGivesZerosNotAnError() {
        var rows = EquityRules.profile(List.of());
        assertThat(row(rows, "TOTAL").total() == 0).isTrue();
    }

    @Test
    void levelsAreCheckedAndNormalised() {
        assertThat(EquityRules.levelProblem("top_management") == null).isTrue();
        assertThat(EquityRules.levelProblem("") == null).isTrue();
        assertThat(EquityRules.levelProblem(null) == null).isTrue();
        assertThat(EquityRules.levelProblem("CEO") != null).isTrue();
        assertThat("TOP_MANAGEMENT".equals(EquityRules.normaliseLevel(" top_management "))).isTrue();
        assertThat(EquityRules.normaliseLevel("  ") == null).isTrue();
        assertThat(EquityRules.LEVELS.size() == 7).isTrue();
    }
}
