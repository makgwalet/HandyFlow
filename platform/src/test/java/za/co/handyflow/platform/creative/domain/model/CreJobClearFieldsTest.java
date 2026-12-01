package za.co.handyflow.platform.creative.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreJobClearFieldsTest {

    private CreJob job() {
        return CreJob.create(TenantId.of(UUID.randomUUID()), null, "Client", "c@example.com", "Logo", "OTHER", "desc", "brief", null,
                LocalDate.of(2026, 12, 31), new BigDecimal("100"), new BigDecimal("200"), UUID.randomUUID(), "note", UUID.randomUUID());
    }

    @Test @DisplayName("a field left out of an update is unchanged")
    void nullLeavesFieldAlone() {
        CreJob j = job();
        j.updateDetails("New title", null, null, null, null, null, null, null, null, null);
        assertThat(j.getTitle()).isEqualTo("New title");
        assertThat(j.getDueDate()).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(j.getBudget()).isEqualByComparingTo("100");
    }

    @Test @DisplayName("a field named in clearFields is emptied and the others stay")
    void clearsNamedFields() {
        CreJob j = job();
        j.clearFields(List.of("dueDate", "budget", "assignedTo", "notes", "nonsense"));
        assertThat(j.getDueDate()).isNull();
        assertThat(j.getBudget()).isNull();
        assertThat(j.getAssignedTo()).isNull();
        assertThat(j.getNotes()).isNull();
        assertThat(j.getQuotedAmount()).isEqualByComparingTo("200");
        assertThat(j.getTitle()).isEqualTo("Logo");
    }

    @Test @DisplayName("clearing nothing, or null, changes nothing")
    void clearNothing() {
        CreJob j = job();
        j.clearFields(null);
        j.clearFields(List.of());
        assertThat(j.getDueDate()).isNotNull();
    }
}
