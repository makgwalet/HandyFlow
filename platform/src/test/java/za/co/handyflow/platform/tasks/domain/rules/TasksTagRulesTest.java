package za.co.handyflow.platform.tasks.domain.rules;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class TasksTagRulesTest {

    @Test
    void nullAndBlankMeanNoTags() {
        assertThat(TasksTagRules.normalise(null)).isEmpty();
        assertThat(TasksTagRules.normalise(Arrays.asList("  ", "", null))).isEmpty();
    }

    @Test
    void trimsAndSqueezesSpaces() {
        assertThat(TasksTagRules.normalise(List.of("  site   visit "))).containsExactly("site visit");
    }

    @Test
    void sameTagInAnyCaseIsKeptOnceWithTheFirstSpelling() {
        assertThat(TasksTagRules.normalise(List.of("Urgent", "urgent", "URGENT", "Quote"))).containsExactly("Urgent", "Quote");
    }

    @Test
    void tooLongATagIsRefused() {
        assertThat(TasksTagRules.normalise(List.of("x".repeat(30)))).hasSize(1);
        assertThrows(IllegalArgumentException.class, () -> TasksTagRules.normalise(List.of("x".repeat(31))));
    }

    @Test
    void moreThanTenTagsIsRefused() {
        List<String> ten = new ArrayList<>();
        for (int i = 0; i < 10; i++) ten.add("t" + i);
        assertThat(TasksTagRules.normalise(ten)).hasSize(10);
        ten.add("t10");
        assertThrows(IllegalArgumentException.class, () -> TasksTagRules.normalise(ten));
    }

    @Test
    void controlCharactersAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> TasksTagRules.normalise(List.of("bad\u0007tag")));
    }
}
