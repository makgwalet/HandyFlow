package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.EquityPayRules.Group;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EquityPayRulesTest {

    private static BigDecimal d(String v) { return new BigDecimal(v); }
    private static EquityRules.Person p(String level, String gender, String race) { return new EquityRules.Person(level, gender, race, "South African", false); }

    private static Group find(List<Group> gs, String level, String column) {
        for (Group g : gs) if (g.level().equals(level) && (column == null ? g.column() == null : column.equals(g.column()))) return g;
        return null;
    }

    @Test
    void yearlyFigureOnlyForMonthlyAndWeeklyPay() {
        assertThat(EquityPayRules.annual("MONTHLY", d("1000")).compareTo(d("12000")) == 0).isTrue();
        assertThat(EquityPayRules.annual("weekly", d("100")).compareTo(d("5200")) == 0).isTrue();
        assertThat(EquityPayRules.annual("HOURLY", d("100")) == null).isTrue();
        assertThat(EquityPayRules.annual("MONTHLY", null) == null).isTrue();
        assertThat(EquityPayRules.annual(null, d("1")) == null).isTrue();
        assertThat(EquityPayRules.annual("MONTHLY", d("-1")) == null).isTrue();
    }

    @Test
    void highestLowestMeanAndMedianPerLevelAndPerGroup() {
        var people = List.of(p("TOP_MANAGEMENT", "MALE", "WHITE"), p("TOP_MANAGEMENT", "FEMALE", "AFRICAN"), p("TOP_MANAGEMENT", "FEMALE", "AFRICAN"), p("TOP_MANAGEMENT", "FEMALE", "AFRICAN"));
        var pay = List.of(d("1000000"), d("600000"), d("800000"), d("700000"));
        var res = EquityPayRules.summarise(people, pay);
        Group all = find(res.groups(), "TOP_MANAGEMENT", null);
        assertThat(all.count() == 4).isTrue();
        assertThat(all.highest().compareTo(d("1000000")) == 0).isTrue();
        assertThat(all.lowest().compareTo(d("600000")) == 0).isTrue();
        assertThat(all.mean().compareTo(d("775000")) == 0).isTrue();
        assertThat(all.median().compareTo(d("750000")) == 0).isTrue();   // even count: average of the two in the middle
        Group af = find(res.groups(), "TOP_MANAGEMENT", "AFRICAN_FEMALE");
        assertThat(af.count() == 3).isTrue();
        assertThat(af.median().compareTo(d("700000")) == 0).isTrue();    // odd count: the middle one
        assertThat(af.highest().compareTo(d("800000")) == 0).isTrue();
        Group wm = find(res.groups(), "TOP_MANAGEMENT", "WHITE_MALE");
        assertThat(wm.count() == 1).isTrue();
        assertThat(wm.highest().compareTo(wm.lowest()) == 0).isTrue();
    }

    @Test
    void peopleWithoutAYearlyFigureAreCountedAsLeftOutNotAsZero() {
        var people = List.of(p("UNSKILLED", "MALE", "AFRICAN"), p("UNSKILLED", "MALE", "AFRICAN"));
        List<BigDecimal> pay = new ArrayList<>(); pay.add(d("120000")); pay.add(null);
        var res = EquityPayRules.summarise(people, pay);
        assertThat(res.notCounted() == 1).isTrue();
        assertThat(find(res.groups(), "UNSKILLED", null).count() == 1).isTrue();
        assertThat(find(res.groups(), "UNSKILLED", null).lowest().compareTo(d("120000")) == 0).isTrue();
    }

    @Test
    void foreignNationalsAndUnsetLevelsGoToTheirOwnGroups() {
        var foreign = new EquityRules.Person("SEMI_SKILLED", "FEMALE", "AFRICAN", "Zimbabwean", false);
        var res = EquityPayRules.summarise(List.of(foreign, p(null, "MALE", "COLOURED")), List.of(d("100000"), d("200000")));
        assertThat(find(res.groups(), "SEMI_SKILLED", "FOREIGN_FEMALE") != null).isTrue();
        assertThat(find(res.groups(), "SEMI_SKILLED", "AFRICAN_FEMALE") == null).isTrue();
        assertThat(find(res.groups(), EquityRules.NOT_SET, "COLOURED_MALE") != null).isTrue();
    }

    @Test
    void amountsAreWholeRandRoundedHalfUp() {
        var res = EquityPayRules.summarise(List.of(p("SKILLED_TECHNICAL", "MALE", "INDIAN"), p("SKILLED_TECHNICAL", "MALE", "INDIAN")), List.of(d("100000.50"), d("100001.00")));
        Group g = find(res.groups(), "SKILLED_TECHNICAL", null);
        assertThat(g.highest().scale() == 0).isTrue();
        assertThat(g.lowest().compareTo(d("100001")) == 0).isTrue();   // 100000.50 rounds up
        assertThat(g.highest().compareTo(d("100001")) == 0).isTrue();
    }

    @Test
    void oneFigureForEachPerson() {
        boolean refused = false;
        try { EquityPayRules.summarise(List.of(p("TOP_MANAGEMENT", "MALE", "WHITE")), List.of()); } catch (IllegalArgumentException e) { refused = true; }
        assertThat(refused).isTrue();
    }

    @Test
    void aMovementPeriodIsAtMostAYear() {
        LocalDate a = LocalDate.of(2025, 10, 1);
        assertThat(EquityRules.periodProblem(a, a.plusDays(364)) == null).isTrue();
        assertThat(EquityRules.periodProblem(a, a.plusDays(365)) == null).isTrue();
        assertThat(EquityRules.periodProblem(a, a.plusDays(366)) != null).isTrue();
        assertThat(EquityRules.periodProblem(a, a.minusDays(1)) != null).isTrue();
        assertThat(EquityRules.periodProblem(null, a) != null).isTrue();
        assertThat(EquityRules.periodProblem(a, a) == null).isTrue();
    }
}
