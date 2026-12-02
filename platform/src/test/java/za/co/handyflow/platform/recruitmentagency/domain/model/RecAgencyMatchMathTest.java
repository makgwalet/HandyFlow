package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyMatchMath.CandidateFacts;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyMatchMath.Match;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyMatchMath.RoleFacts;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencyMatchMathTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 2);

    private static RoleFacts role(String must, String nice, Integer years, String province, String location, String arrangement,
                                  BigDecimal salaryMax, String period, LocalDate start, boolean foreign) {
        return new RoleFacts(must, nice, years, province, location, arrangement, salaryMax, period, start, foreign);
    }

    private static CandidateFacts person(String skills, Integer years, String city, String province, boolean relocate,
                                         String notice, BigDecimal expects, String auth, LocalDate permitEnds) {
        return new CandidateFacts(skills, years, city, province, relocate, notice, expects, auth, permitEnds);
    }

    @Test
    void aRoleThatSaysNothingHasNothingToMatchOn() {
        RoleFacts empty = role(null, null, null, null, null, null, null, null, null, true);
        assertThat(RecAgencyMatchMath.hasCriteria(empty)).isFalse();
        assertThat(RecAgencyMatchMath.match(empty, person("Excel", 5, "Pretoria", "Gauteng", false, "IMMEDIATE", null, "SA_CITIZEN", null), TODAY).scored())
                .isFalse();
    }

    @Test
    void aFullMatchScoresOneHundred() {
        RoleFacts r = role("Excel, Pastel", "Power BI", 5, "Gauteng", "Sandton, Johannesburg", "ONSITE",
                new BigDecimal("60000"), "MONTH", TODAY.plusDays(40), true);
        CandidateFacts c = person("Excel, Pastel, Power BI", 6, "Sandton", "Gauteng", false, "ONE_MONTH",
                new BigDecimal("55000"), "SA_CITIZEN", null);
        Match m = RecAgencyMatchMath.match(r, c, TODAY);
        assertThat(m.score()).isEqualTo(100);
        assertThat(m.missingMust()).isEmpty();
        assertThat(m.warnings()).isEmpty();
    }

    @Test
    void missingMustHaveSkillsLowerTheScoreAndAreNamed() {
        RoleFacts r = role("Excel, Pastel, SQL, Power BI", null, null, null, null, null, null, null, null, true);
        Match m = RecAgencyMatchMath.match(r, person("Excel, Pastel", null, null, null, false, null, null, "SA_CITIZEN", null), TODAY);
        assertThat(m.score()).isEqualTo(50);
        assertThat(m.matchedMust()).containsExactly("Excel", "Pastel");
        assertThat(m.missingMust()).containsExactly("SQL", "Power BI");
        assertThat(m.reasons().get(0)).contains("2 of 4").contains("SQL");
    }

    @Test
    void onlyTheThingsTheRoleAsksAboutCount() {
        RoleFacts onlyYears = role(null, null, 3, null, null, null, null, null, null, true);
        assertThat(RecAgencyMatchMath.match(onlyYears, person(null, 4, null, null, false, null, null, "SA_CITIZEN", null), TODAY).score()).isEqualTo(100);
        assertThat(RecAgencyMatchMath.match(onlyYears, person(null, 0, null, null, false, null, null, "SA_CITIZEN", null), TODAY).score()).isZero();
    }

    @Test
    void skillNamesMatchWhenOneContainsTheOther() {
        assertThat(RecAgencyMatchMath.hasSkill(RecAgencySkills.parse("MS Excel, Pastel Partner"), "Excel")).isTrue();
        assertThat(RecAgencyMatchMath.hasSkill(RecAgencySkills.parse("Excel"), "Advanced Excel")).isTrue();
        assertThat(RecAgencyMatchMath.hasSkill(RecAgencySkills.parse("Java"), "JavaScript")).isTrue(); // containment is generous on purpose
        assertThat(RecAgencyMatchMath.hasSkill(RecAgencySkills.parse("Welding"), "Excel")).isFalse();
        assertThat(RecAgencyMatchMath.hasSkill(RecAgencySkills.parse("C"), "Excel")).isFalse(); // too short to contain-match
    }

    @Test
    void locationScoresTownThenProvinceThenWillingnessToMove() {
        RoleFacts r = role(null, null, null, "Gauteng", "Johannesburg", "ONSITE", null, null, null, true);
        assertThat(RecAgencyMatchMath.match(r, person(null, null, "Johannesburg", "Gauteng", false, null, null, "SA_CITIZEN", null), TODAY).score()).isEqualTo(100);
        assertThat(RecAgencyMatchMath.match(r, person(null, null, "Pretoria", "Gauteng", false, null, null, "SA_CITIZEN", null), TODAY).score()).isEqualTo(80);
        assertThat(RecAgencyMatchMath.match(r, person(null, null, "Durban", "KwaZulu-Natal", true, null, null, "SA_CITIZEN", null), TODAY).score()).isEqualTo(50);
        assertThat(RecAgencyMatchMath.match(r, person(null, null, "Durban", "KwaZulu-Natal", false, null, null, "SA_CITIZEN", null), TODAY).score()).isZero();
    }

    @Test
    void aRemoteRoleIgnoresWhereTheyLive() {
        RoleFacts r = role(null, null, null, null, null, "REMOTE", null, null, null, true);
        assertThat(RecAgencyMatchMath.match(r, person(null, null, "Durban", "KwaZulu-Natal", false, null, null, "SA_CITIZEN", null), TODAY).score()).isEqualTo(100);
    }

    @Test
    void aMissingLocationIsAWarningNotAHiddenPenalty() {
        RoleFacts r = role(null, null, null, "Gauteng", null, "ONSITE", null, null, null, true);
        Match m = RecAgencyMatchMath.match(r, person(null, null, null, null, false, null, null, "SA_CITIZEN", null), TODAY);
        assertThat(m.warnings()).contains("Where they live is not recorded");
    }

    @Test
    void noticeIsComparedWithTheStartDate() {
        RoleFacts r = role(null, null, null, null, null, null, null, null, TODAY.plusDays(30), true);
        assertThat(RecAgencyMatchMath.match(r, person(null, null, null, null, false, "TWO_WEEKS", null, "SA_CITIZEN", null), TODAY).score()).isEqualTo(100);
        assertThat(RecAgencyMatchMath.match(r, person(null, null, null, null, false, "ONE_MONTH", null, "SA_CITIZEN", null), TODAY).score()).isEqualTo(100);
        int late = RecAgencyMatchMath.match(r, person(null, null, null, null, false, "TWO_MONTHS", null, "SA_CITIZEN", null), TODAY).score();
        assertThat(late).isBetween(1, 99);
        assertThat(RecAgencyMatchMath.match(r, person(null, null, null, null, false, "THREE_MONTHS_PLUS", null, "SA_CITIZEN", null), TODAY).score()).isZero();
    }

    @Test
    void payIsReadPerMonthWhateverThePeriod() {
        RoleFacts yearly = role(null, null, null, null, null, null, new BigDecimal("600000"), "YEAR", null, true); // 50 000 a month
        assertThat(RecAgencyMatchMath.match(yearly, person(null, null, null, null, false, null, new BigDecimal("48000"), "SA_CITIZEN", null), TODAY).score()).isEqualTo(100);
        Match slightly = RecAgencyMatchMath.match(yearly, person(null, null, null, null, false, null, new BigDecimal("54000"), "SA_CITIZEN", null), TODAY);
        assertThat(slightly.score()).isEqualTo(50);
        assertThat(slightly.warnings()).contains("Expects slightly more than the role pays");
        Match far = RecAgencyMatchMath.match(yearly, person(null, null, null, null, false, null, new BigDecimal("80000"), "SA_CITIZEN", null), TODAY);
        assertThat(far.score()).isZero();
        assertThat(far.warnings()).contains("Expects more than the role pays");
    }

    @Test
    void hourlyPayIsNotComparedWithAMonthlyExpectation() {
        RoleFacts hourly = role(null, null, null, null, null, null, new BigDecimal("150"), "HOUR", null, true);
        assertThat(RecAgencyMatchMath.hasCriteria(hourly)).isFalse();
    }

    @Test
    void rightToWorkProblemsAreWarningsBesideTheScore() {
        RoleFacts r = role("Excel", null, null, null, null, null, null, null, null, false);
        Match needs = RecAgencyMatchMath.match(r, person("Excel", null, null, null, false, null, null, "NEEDS_PERMIT", null), TODAY);
        assertThat(needs.score()).isEqualTo(100);
        assertThat(needs.warnings()).anyMatch(w -> w.contains("not open to non-citizens"));

        Match expired = RecAgencyMatchMath.match(r, person("Excel", null, null, null, false, null, null, "WORK_PERMIT", TODAY.minusDays(1)), TODAY);
        assertThat(expired.warnings()).anyMatch(w -> w.startsWith("Work permit expired"));

        Match ending = RecAgencyMatchMath.match(r, person("Excel", null, null, null, false, null, null, "WORK_PERMIT", TODAY.plusDays(30)), TODAY);
        assertThat(ending.warnings()).anyMatch(w -> w.startsWith("Work permit ends"));

        Match unknown = RecAgencyMatchMath.match(r, person("Excel", null, null, null, false, null, null, null, null), TODAY);
        assertThat(unknown.warnings()).contains("Right to work not recorded");
    }
}
