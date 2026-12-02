package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class CreTemplateRulesTest {

    private static CreTemplateRules.Item item(String stage, String title, String hours, Integer offset) {
        return new CreTemplateRules.Item(stage, title, hours == null ? null : new BigDecimal(hours), offset);
    }

    @Test @DisplayName("Items need a name, sensible hours and offsets, and a count within the limit")
    void problem() {
        assertThat(CreTemplateRules.problem(List.of(item(null, "Draft", "2", 0)))).isNull();
        assertThat(CreTemplateRules.problem(List.of())).contains("at least one");
        assertThat(CreTemplateRules.problem(List.of(item(null, " ", null, null)))).contains("name");
        assertThat(CreTemplateRules.problem(List.of(item(null, "A", "0", null)))).contains("Estimated hours");
        assertThat(CreTemplateRules.problem(List.of(item(null, "A", null, -1)))).contains("Days after");
        assertThat(CreTemplateRules.problem(List.of(item(null, "A", null, 731)))).contains("Days after");
        List<CreTemplateRules.Item> many = new ArrayList<>();
        for (int i = 0; i < 101; i++) many.add(item(null, "T" + i, null, null));
        assertThat(CreTemplateRules.problem(many)).contains("at most 100");
    }

    @Test @DisplayName("Applying dates tasks from the start, groups stages in order, and dates a stage by its latest task")
    void apply() {
        LocalDate start = LocalDate.of(2026, 12, 1);
        var a = CreTemplateRules.apply(List.of(
                item("Design", "Concepts", "4", 2),
                item(null, "Kick-off", null, 0),
                item("Design", "Final artwork", "6", 5),
                item("Print", "Proof the print", null, null)), start);
        assertThat(a.loose()).hasSize(1);
        assertThat(a.loose().get(0).due()).isEqualTo(start);
        assertThat(a.stages()).extracting(CreTemplateRules.Stage::title).containsExactly("Design", "Print");
        assertThat(a.stages().get(0).due()).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(a.stages().get(0).tasks()).hasSize(2);
        assertThat(a.stages().get(1).due()).isNull();
        assertThat(a.stages().get(1).tasks().get(0).due()).isNull();
    }

    @Test @DisplayName("A blank stage means no stage")
    void blankStage() {
        var a = CreTemplateRules.apply(List.of(item("  ", "Solo", null, null)), LocalDate.of(2026, 12, 1));
        assertThat(a.loose()).hasSize(1);
        assertThat(a.stages()).isEmpty();
    }

    @Test @DisplayName("Saving a plan counts offsets from its earliest due date and leaves undated tasks undated")
    void fromPlan() {
        var items = CreTemplateRules.fromPlan(List.of(
                new CreTemplateRules.PlanTask("Design", "A", new BigDecimal("3"), LocalDate.of(2026, 12, 10)),
                new CreTemplateRules.PlanTask("Design", "B", null, LocalDate.of(2026, 12, 14)),
                new CreTemplateRules.PlanTask(null, "C", null, null)));
        assertThat(items.get(0).dayOffset()).isEqualTo(0);
        assertThat(items.get(1).dayOffset()).isEqualTo(4);
        assertThat(items.get(2).dayOffset()).isNull();
        assertThat(items.get(0).stage()).isEqualTo("Design");
    }

    @Test @DisplayName("A plan with no dates saves no offsets")
    void fromUndatedPlan() {
        var items = CreTemplateRules.fromPlan(List.of(new CreTemplateRules.PlanTask(null, "A", null, null)));
        assertThat(items.get(0).dayOffset()).isNull();
    }
}
