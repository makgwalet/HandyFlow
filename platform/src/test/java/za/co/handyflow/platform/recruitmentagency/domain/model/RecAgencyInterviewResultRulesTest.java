package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInterviewResultRules.Criterion;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyInterviewResultRulesTest {

    @Test
    void aResultNeedsARatingAndARecommendation() {
        assertThatThrownBy(() -> RecAgencyInterviewResultRules.check(null, "YES", null)).hasMessageContaining("1 to 5");
        assertThatThrownBy(() -> RecAgencyInterviewResultRules.check(6, "YES", null)).hasMessageContaining("1 to 5");
        assertThatThrownBy(() -> RecAgencyInterviewResultRules.check(3, null, null)).hasMessageContaining("put them forward");
        assertThatThrownBy(() -> RecAgencyInterviewResultRules.check(3, "PERHAPS", null)).hasMessageContaining("put them forward");
        var c = RecAgencyInterviewResultRules.check(4, " strong_yes ", null);
        assertThat(c.recommendation()).isEqualTo("STRONG_YES");
        assertThat(c.criteria()).isEmpty();
    }

    @Test
    void scoresAreTidiedAndCheckedAndCannotRepeat() {
        var c = RecAgencyInterviewResultRules.check(4, "YES", List.of(new Criterion("  Technical   skills ", 5), new Criterion("Culture|fit\nline", 3)));
        assertThat(c.criteria()).extracting(Criterion::name).containsExactly("Technical skills", "Culture fit line");
        assertThatThrownBy(() -> RecAgencyInterviewResultRules.check(4, "YES", List.of(new Criterion("A", 0)))).hasMessageContaining("1 to 5");
        assertThatThrownBy(() -> RecAgencyInterviewResultRules.check(4, "YES", List.of(new Criterion(" ", 3)))).hasMessageContaining("needs a name");
        assertThatThrownBy(() -> RecAgencyInterviewResultRules.check(4, "YES", List.of(new Criterion("A", 3), new Criterion("a", 4)))).hasMessageContaining("twice");
        assertThatThrownBy(() -> RecAgencyInterviewResultRules.check(4, "YES", List.of(new Criterion("x".repeat(61), 3)))).hasMessageContaining("too long");
        List<Criterion> many = new ArrayList<>();
        for (int i = 0; i < 13; i++) many.add(new Criterion("C" + i, 3));
        assertThatThrownBy(() -> RecAgencyInterviewResultRules.check(4, "YES", many)).hasMessageContaining("at most 12");
    }

    @Test
    void scoresSurviveBeingStoredAsTextAndAverageToOneDecimal() {
        var list = List.of(new Criterion("Technical skills", 5), new Criterion("Communication", 4), new Criterion("Fit", 4));
        String text = RecAgencyInterviewResultRules.encode(list);
        assertThat(RecAgencyInterviewResultRules.decode(text)).isEqualTo(list);
        assertThat(RecAgencyInterviewResultRules.average(list)).isEqualByComparingTo("4.3");
        assertThat(RecAgencyInterviewResultRules.encode(List.of())).isNull();
        assertThat(RecAgencyInterviewResultRules.decode(null)).isEmpty();
        assertThat(RecAgencyInterviewResultRules.decode("junk\n9|bad\n3|Good")).containsExactly(new Criterion("Good", 3));
        assertThat(RecAgencyInterviewResultRules.average(List.of())).isNull();
    }
}
