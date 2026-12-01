package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.creative.domain.model.CreJob;
import za.co.handyflow.platform.creative.domain.model.CreScopeChange;
import za.co.handyflow.platform.creative.domain.repository.CreJobRepository;
import za.co.handyflow.platform.creative.domain.repository.CreRevisionRepository;
import za.co.handyflow.platform.creative.domain.repository.CreScopeChangeRepository;
import za.co.handyflow.platform.creative.dto.ScopeChangeRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreativeScopeServiceTest {

    @Mock private CreRevisionRepository revisionRepo;
    @Mock private CreScopeChangeRepository scopeRepo;
    @Mock private CreJobRepository jobRepo;
    @Mock private AuditTrailFacade auditTrail;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());
    private final List<CreScopeChange> changes = new ArrayList<>();

    private CreativeScopeService service() {
        lenient().when(scopeRepo.findByJobIdOrderByCreatedAtDesc(any())).thenAnswer(i -> List.copyOf(changes));
        return new CreativeScopeService(revisionRepo, scopeRepo, jobRepo, auditTrail);
    }

    private CreJob job() {
        CreJob j = CreJob.create(MINE, null, "Client", null, "Logo", "OTHER", null, null, null, null, null, null, null, null, UUID.randomUUID());
        when(jobRepo.findByIdAndTenantId(j.getId(), MINE)).thenReturn(Optional.of(j));
        return j;
    }

    private CreScopeChange change(UUID jobId, String amount) {
        CreScopeChange c = CreScopeChange.create(MINE, jobId, "Extra banner", null, new BigDecimal(amount), null, UUID.randomUUID());
        changes.add(c);
        lenient().when(scopeRepo.findById(c.getId())).thenReturn(Optional.of(c));
        return c;
    }

    @Test @DisplayName("a new scope change starts as proposed and does not count as approved")
    void proposed() {
        CreativeScopeService s = service();
        CreJob j = job();
        s.create(MINE, j.getId(), new ScopeChangeRequest(" Extra banner ", null, new BigDecimal("500"), null), UUID.randomUUID());
        org.mockito.ArgumentCaptor<CreScopeChange> c = org.mockito.ArgumentCaptor.forClass(CreScopeChange.class);
        verify(scopeRepo).save(c.capture());
        assertThat(c.getValue().getStatus()).isEqualTo("PROPOSED");
        assertThat(c.getValue().getTitle()).isEqualTo("Extra banner");
        assertThat(s.approvedAmount(j.getId())).isEqualByComparingTo("0");
    }

    @Test @DisplayName("approving counts the amount; a decided change cannot be decided again")
    void approveOnce() {
        CreativeScopeService s = service();
        CreJob j = job();
        CreScopeChange c = change(j.getId(), "750");
        UUID me = UUID.randomUUID();

        var r = s.approve(MINE, j.getId(), c.getId(), "Agreed by email", me);

        assertThat(c.getStatus()).isEqualTo("APPROVED");
        assertThat(c.getDecidedBy()).isEqualTo(me);
        assertThat(r.approvedAmount()).isEqualByComparingTo("750");
        assertThat(r.proposedAmount()).isEqualByComparingTo("0");
        assertThatThrownBy(() -> s.reject(MINE, j.getId(), c.getId(), null, me))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> {
                    assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(e.getErrorCode()).isEqualTo("CREATIVE_SCOPE_CHANGE_DECIDED");
                });
    }

    @Test @DisplayName("a rejected change does not count")
    void rejected() {
        CreativeScopeService s = service();
        CreJob j = job();
        CreScopeChange c = change(j.getId(), "300");
        var r = s.reject(MINE, j.getId(), c.getId(), null, UUID.randomUUID());
        assertThat(r.approvedAmount()).isEqualByComparingTo("0");
        assertThat(c.getStatus()).isEqualTo("REJECTED");
    }

    @Test @DisplayName("a delivered or cancelled job refuses new scope changes and decisions")
    void closed() {
        CreativeScopeService s = service();
        CreJob j = job();
        CreScopeChange c = change(j.getId(), "100");
        j.cancel();
        assertThatThrownBy(() -> s.create(MINE, j.getId(), new ScopeChangeRequest("x", null, BigDecimal.ONE, null), null))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CREATIVE_SCOPE_CLOSED"));
        assertThatThrownBy(() -> s.approve(MINE, j.getId(), c.getId(), null, null)).isInstanceOf(HandyFlowException.class);
        verify(scopeRepo, never()).save(any());
    }

    @Test @DisplayName("another job's scope change is not found")
    void otherJob() {
        CreativeScopeService s = service();
        CreJob j = job();
        CreScopeChange c = change(UUID.randomUUID(), "100");
        assertThatThrownBy(() -> s.approve(MINE, j.getId(), c.getId(), null, null)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test @DisplayName("another tenant's job is not found")
    void otherTenant() {
        CreativeScopeService s = service();
        UUID id = UUID.randomUUID();
        when(jobRepo.findByIdAndTenantId(id, MINE)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> s.list(MINE, id)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> s.revisions(MINE, id)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test @DisplayName("revisions report used, remaining and which rounds are over the allowance")
    void revisions() {
        CreativeScopeService s = service();
        CreJob j = job();
        j.attachQuote(UUID.randomUUID(), "Q-1", new BigDecimal("1000"), null, null, 1);
        var r1 = round(j.getId(), 1);
        var r2 = round(j.getId(), 2);
        when(revisionRepo.findByJobIdOrderByRoundNumberAsc(j.getId())).thenReturn(List.of(r1, r2));

        var r = s.revisions(MINE, j.getId());

        assertThat(r.included()).isEqualTo(1);
        assertThat(r.used()).isEqualTo(2);
        assertThat(r.remaining()).isZero();
        assertThat(r.overAllowance()).isTrue();
        assertThat(r.rounds().get(0).overAllowance()).isFalse();
        assertThat(r.rounds().get(1).overAllowance()).isTrue();
    }

    private static za.co.handyflow.platform.creative.domain.model.CreRevision round(UUID jobId, int n) {
        var r = org.mockito.Mockito.mock(za.co.handyflow.platform.creative.domain.model.CreRevision.class);
        lenient().when(r.getRoundNumber()).thenReturn(n);
        lenient().when(r.getId()).thenReturn(UUID.randomUUID());
        return r;
    }
}
