package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeskCsatRulesTest {

    @Test
    void onlyFinishedTicketsCanBeRated() {
        assertThat(DeskCsatRules.canRate("RESOLVED")).isTrue();
        assertThat(DeskCsatRules.canRate("CLOSED")).isTrue();
        assertThat(DeskCsatRules.canRate("OPEN")).isFalse();
        assertThat(DeskCsatRules.canRate("WAITING_ON_CUSTOMER")).isFalse();
    }

    @Test
    void ratingIsOneToFive() {
        assertThat(DeskCsatRules.validRating(1)).isTrue();
        assertThat(DeskCsatRules.validRating(5)).isTrue();
        assertThat(DeskCsatRules.validRating(0)).isFalse();
        assertThat(DeskCsatRules.validRating(6)).isFalse();
        assertThat(DeskCsatRules.validRating(null)).isFalse();
    }

    @Test
    void commentIsTrimmedAndCut() {
        assertThat(DeskCsatRules.cleanComment("  great  ")).isEqualTo("great");
        assertThat(DeskCsatRules.cleanComment("   ")).isNull();
        assertThat(DeskCsatRules.cleanComment(null)).isNull();
        assertThat(DeskCsatRules.cleanComment("x".repeat(2000))).hasSize(DeskCsatRules.MAX_COMMENT);
    }

    @Test
    void averageAndSatisfaction() {
        assertThat(DeskCsatRules.average(0, 0)).isNull();
        assertThat(DeskCsatRules.average(13, 3)).isEqualTo(4.3);
        assertThat(DeskCsatRules.percentSatisfied(0, 0, 0)).isNull();
        assertThat(DeskCsatRules.percentSatisfied(2, 1, 4)).isEqualTo(75);
    }
}
