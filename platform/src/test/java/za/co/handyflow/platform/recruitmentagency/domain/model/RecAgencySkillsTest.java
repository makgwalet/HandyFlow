package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencySkillsTest {

    @Test
    void skillsAreTrimmedAndJoinedTheSameWay() {
        assertThat(RecAgencySkills.normalise("  Excel ,Pastel;  Power  BI \n SQL")).isEqualTo("Excel, Pastel, Power BI, SQL");
    }

    @Test
    void repeatsAreDroppedIgnoringCapitalsAndTheFirstSpellingWins() {
        assertThat(RecAgencySkills.normalise("excel, Excel, EXCEL, Word")).isEqualTo("excel, Word");
    }

    @Test
    void nothingMeansNull() {
        assertThat(RecAgencySkills.normalise(null)).isNull();
        assertThat(RecAgencySkills.normalise("  ,, ; ")).isNull();
    }

    @Test
    void longSkillsAndLongListsAreCapped() {
        assertThat(RecAgencySkills.parse("x".repeat(100)).get(0)).hasSize(RecAgencySkills.MAX_TAG_LENGTH);
        StringBuilder many = new StringBuilder();
        for (int i = 0; i < 100; i++) many.append("skill").append(i).append(',');
        assertThat(RecAgencySkills.parse(many.toString())).hasSize(RecAgencySkills.MAX_TAGS);
    }

    @Test
    void keysAreLowerCaseForComparing() {
        assertThat(RecAgencySkills.keys("Excel, Power BI")).containsExactly("excel", "power bi");
    }
}
