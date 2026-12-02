package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DeskPriorityMatrixTest {

    @Test void defaultGrid() {
        assertThat(DeskPriorityMatrix.defaultPriority("HIGH", "HIGH")).isEqualTo("URGENT");
        assertThat(DeskPriorityMatrix.defaultPriority("HIGH", "MEDIUM")).isEqualTo("HIGH");
        assertThat(DeskPriorityMatrix.defaultPriority("MEDIUM", "HIGH")).isEqualTo("HIGH");
        assertThat(DeskPriorityMatrix.defaultPriority("MEDIUM", "MEDIUM")).isEqualTo("NORMAL");
        assertThat(DeskPriorityMatrix.defaultPriority("HIGH", "LOW")).isEqualTo("NORMAL");
        assertThat(DeskPriorityMatrix.defaultPriority("LOW", "MEDIUM")).isEqualTo("LOW");
        assertThat(DeskPriorityMatrix.defaultPriority("LOW", "LOW")).isEqualTo("LOW");
    }

    @Test void companyOverrideWinsAndOtherCellsKeepTheDefault() {
        Map<String, String> o = Map.of(DeskPriorityMatrix.key("LOW", "LOW"), "NORMAL");
        assertThat(DeskPriorityMatrix.resolve("LOW", "LOW", o)).isEqualTo("NORMAL");
        assertThat(DeskPriorityMatrix.resolve("HIGH", "HIGH", o)).isEqualTo("URGENT");
        assertThat(DeskPriorityMatrix.resolve("HIGH", "HIGH", null)).isEqualTo("URGENT");
    }

    @Test void badLevelsAreRefused() {
        assertThatThrownBy(() -> DeskPriorityMatrix.resolve("HUGE", "LOW", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DeskPriorityMatrix.resolve("LOW", null, null)).isInstanceOf(IllegalArgumentException.class);
    }
}
