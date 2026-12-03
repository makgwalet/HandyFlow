package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RecAgencyTempInvoiceTest {

    @Test
    void aTempInvoiceHasNoPlacementAndIsMarkedTemp() {
        var inv = RecAgencyInvoice.createTemp(UUID.randomUUID(), UUID.randomUUID(), "RAI00007", "Temp staffing", LocalDate.of(2026, 12, 4),
                LocalDate.of(2027, 1, 3), new BigDecimal("1000.00"), new BigDecimal("150.00"));
        assertThat(inv.getPlacementId()).isNull();
        assertThat(inv.isTemp()).isTrue();
        assertThat(inv.getTotal()).isEqualByComparingTo("1150.00");
        assertThat(inv.getStatus()).isEqualTo("DRAFT");
    }

    @Test
    void aPlacementInvoiceIsNotTemp() {
        var inv = RecAgencyInvoice.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "RAI00008", "Placement fee", LocalDate.of(2026, 12, 4),
                LocalDate.of(2027, 1, 3), new BigDecimal("1000.00"), BigDecimal.ZERO);
        assertThat(inv.isTemp()).isFalse();
        assertThat(inv.getPlacementId()).isNotNull();
    }
}
