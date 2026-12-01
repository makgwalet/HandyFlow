package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreJobBrief;
import za.co.handyflow.platform.creative.domain.repository.CreJobBriefRepository;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.dto.BriefRequest;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeBriefServiceTest {

    @Mock private CreJobBriefRepository briefRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private AuditTrailFacade auditTrail;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());

    private CreativeBriefService service() { return new CreativeBriefService(briefRepo, jobRepo, auditTrail); }

    private CreJob job() {
        CreJob j = CreJob.create(MINE, null, "Client", null, "Logo", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(j.getId(), MINE)).thenReturn(Optional.of(j));
        return j;
    }

    @Test @DisplayName("a job with no brief reads as an empty, incomplete brief")
    void emptyBrief() {
        CreJob j = job();
        when(briefRepo.findById(j.getId())).thenReturn(Optional.empty());
        var b = service().get(MINE, j.getId());
        assertThat(b.complete()).isFalse();
        assertThat(b.missing()).containsExactly("objectives", "targetAudience", "deliverables");
    }

    @Test @DisplayName("saving a brief with the three required fields makes it complete; a field left empty is cleared")
    void save() {
        CreJob j = job();
        when(briefRepo.findById(j.getId())).thenReturn(Optional.empty());
        var b = service().save(MINE, j.getId(), new BriefRequest("Launch", "Students", "Warm", " ", "Logo", null, null, null, null), UUID.randomUUID());
        assertThat(b.complete()).isTrue();
        assertThat(b.tone()).isEqualTo("Warm");
        assertThat(b.keyMessage()).isNull();
        verify(briefRepo).save(any());
    }

    @Test @DisplayName("a brief for another tenant's job, or a deleted job, is not found")
    void notFound() {
        CreJob other = CreJob.create(TenantId.of(UUID.randomUUID()), null, "C", null, "T", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(other.getId(), MINE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service().get(MINE, other.getId())).isInstanceOf(ResourceNotFoundException.class);

        CreJob deleted = job();
        ReflectionTestUtils.setField(deleted, "deletedAt", Instant.now());
        assertThatThrownBy(() -> service().save(MINE, deleted.getId(), new BriefRequest(null, null, null, null, null, null, null, null, null), null))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(briefRepo, never()).save(any());
    }
}
