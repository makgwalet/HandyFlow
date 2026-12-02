package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.creative.domain.repository.CreTaskRepository;
import za.co.handyflow.platform.creative.domain.repository.CreTimeEntryRepository;
import za.co.handyflow.platform.creative.dto.CapacityResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeCapacityServiceTest {

    @Mock private CreTaskRepository taskRepo;
    @Mock private CreTimeEntryRepository timeRepo;
    private CreativeCapacityService service;
    private final TenantId tenant = TenantId.of(UUID.randomUUID());

    @BeforeEach
    void setUp() {
        service = new CreativeCapacityService(taskRepo, timeRepo);
        lenient().when(taskRepo.findOpenForCapacity(any(), any())).thenReturn(List.of());
        lenient().when(timeRepo.hoursByUser(any(), any(), any())).thenReturn(List.of());
    }

    @Test @DisplayName("Defaults to four weeks of 40 hours, starting on a Monday")
    void defaults() {
        CapacityResponse r = service.report(tenant, null, null);
        assertThat(r.weekStarts()).hasSize(4);
        assertThat(r.weekStarts().get(0).getDayOfWeek()).isEqualTo(java.time.DayOfWeek.MONDAY);
        assertThat(r.hoursPerWeek()).isEqualByComparingTo("40");
        assertThat(r.rows()).isEmpty();
        assertThat(r.truncated()).isFalse();
    }

    @Test @DisplayName("Weeks and hours outside the allowed range are a 400")
    void rejectsBadInput() {
        assertThatThrownBy(() -> service.report(tenant, 0, null)).isInstanceOf(HandyFlowException.class).extracting("status").isEqualTo(HttpStatus.BAD_REQUEST);
        assertThatThrownBy(() -> service.report(tenant, 9, null)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> service.report(tenant, 4, BigDecimal.ZERO)).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> service.report(tenant, 4, new BigDecimal("169"))).isInstanceOf(HandyFlowException.class);
    }
}
