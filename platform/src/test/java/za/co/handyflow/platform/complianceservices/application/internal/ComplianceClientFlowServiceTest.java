package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.complianceservices.domain.model.ComplianceClient;
import za.co.handyflow.platform.complianceservices.domain.repository.*;
import za.co.handyflow.platform.complianceservices.dto.ClientFlowDtos.BulkResult;
import za.co.handyflow.platform.complianceservices.dto.ClientFlowDtos.Overview;
import za.co.handyflow.platform.complianceservices.dto.DeadlineGenerationDtos.GenerationResult;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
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
class ComplianceClientFlowServiceTest {

    private static final TenantId TENANT = TenantId.generate();
    private static final LocalDate TODAY = LocalDate.of(2027, 3, 1);
    private static final UUID ME = UUID.randomUUID();

    @Mock ComplianceClientRepository clients;
    @Mock ClientComplianceDeadlineRepository deadlines;
    @Mock ComplianceDocumentRequestRepository requests;
    @Mock ComplianceAgreementRepository agreements;
    @Mock ComplianceClientObligationRepository obligations;
    @Mock CompliancePortalGrantRepository grants;
    @Mock ClientDeadlineGenerationService generation;

    ComplianceClientFlowService service;
    ComplianceClient a, b;

    @BeforeEach
    void setUp() {
        service = new ComplianceClientFlowService(clients, deadlines, requests, agreements, obligations, grants, generation);
        a = ComplianceClient.create(TENANT, "Alpha", null, null, null, null, ME);
        b = ComplianceClient.create(TENANT, "Bravo", null, null, null, null, ME);
        lenient().when(clients.findByIdForTenant(TENANT, a.getId())).thenReturn(Optional.of(a));
        lenient().when(clients.findByIdForTenant(TENANT, b.getId())).thenReturn(Optional.of(b));
    }

    @Test
    @DisplayName("Counts add active and inactive")
    void counts() {
        when(clients.countByStatus(TENANT, "ACTIVE")).thenReturn(7L);
        when(clients.countByStatus(TENANT, "INACTIVE")).thenReturn(2L);
        var c = service.counts(TENANT);
        assertThat(c.total()).isEqualTo(9);
        assertThat(c.active()).isEqualTo(7);
        assertThat(c.inactive()).isEqualTo(2);
    }

    @Test
    @DisplayName("Setting the owner saves it, and clearing it with null is allowed")
    void owner() {
        UUID person = UUID.randomUUID();
        service.assignOwner(TENANT, a.getId(), person, ME);
        assertThat(a.getOwnerUserId()).isEqualTo(person);
        service.assignOwner(TENANT, a.getId(), null, ME);
        assertThat(a.getOwnerUserId()).isNull();
    }

    @Test
    @DisplayName("Bulk owner does each client; an unknown one is reported and the rest still done")
    void bulkOwner() {
        UUID missing = UUID.randomUUID();
        UUID person = UUID.randomUUID();
        when(clients.findByIdForTenant(TENANT, missing)).thenReturn(Optional.empty());
        BulkResult r = service.bulkAssignOwner(TENANT, List.of(a.getId(), missing, b.getId(), a.getId()), person, ME);
        assertThat(r.done()).isEqualTo(2);
        assertThat(r.failed()).isEqualTo(1);
        assertThat(r.failures().get(0).clientId()).isEqualTo(missing);
        assertThat(a.getOwnerUserId()).isEqualTo(person);
        assertThat(b.getOwnerUserId()).isEqualTo(person);
    }

    @Test
    @DisplayName("Bulk actions refuse an empty choice")
    void bulkEmpty() {
        assertThatThrownBy(() -> service.bulkAssignOwner(TENANT, List.of(), ME, ME)).isInstanceOf(HandyFlowException.class).hasMessageContaining("at least one");
        assertThatThrownBy(() -> service.bulkGenerate(TENANT, null, ME, TODAY)).isInstanceOf(HandyFlowException.class);
        verify(generation, never()).generate(any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("Bulk generate adds up what was made, and says so for a client with no obligations decided yet")
    void bulkGenerate() {
        when(generation.generate(TENANT, a.getId(), 12, ME, TODAY)).thenReturn(new GenerationResult(TODAY, TODAY.plusMonths(12), 5, 0, 0, List.of()));
        when(generation.generate(TENANT, b.getId(), 12, ME, TODAY)).thenThrow(new HandyFlowException("none", HttpStatus.CONFLICT, "DEADLINES_NO_OBLIGATIONS"));
        BulkResult r = service.bulkGenerate(TENANT, List.of(a.getId(), b.getId()), ME, TODAY);
        assertThat(r.done()).isEqualTo(1);
        assertThat(r.created()).isEqualTo(5);
        assertThat(r.failed()).isEqualTo(1);
        assertThat(r.failures().get(0).message()).isEqualTo("No obligations decided yet");
        assertThat(r.failures().get(0).client()).isEqualTo("Bravo");
    }

    @Test
    @DisplayName("A surprise failure on one client is reported without its detail and does not stop the next")
    void bulkSurprise() {
        when(generation.generate(TENANT, a.getId(), 12, ME, TODAY)).thenThrow(new IllegalStateException("db detail"));
        when(generation.generate(TENANT, b.getId(), 12, ME, TODAY)).thenReturn(new GenerationResult(TODAY, TODAY.plusMonths(12), 2, 0, 0, List.of()));
        BulkResult r = service.bulkGenerate(TENANT, List.of(a.getId(), b.getId()), ME, TODAY);
        assertThat(r.done()).isEqualTo(1);
        assertThat(r.failures().get(0).message()).isEqualTo("Could not be done");
    }

    @Test
    @DisplayName("A client with nothing set up yet shows zero of five steps and no deadlines")
    void overviewEmpty() {
        when(deadlines.findPendingByClient(TENANT, a.getId())).thenReturn(List.of());
        when(deadlines.findLiveByClient(TENANT, a.getId())).thenReturn(List.of());
        when(requests.findForClient(TENANT, a.getId())).thenReturn(List.of());
        when(agreements.findForClient(TENANT, a.getId())).thenReturn(List.of());
        when(obligations.findForClient(TENANT, a.getId())).thenReturn(List.of());
        when(grants.findForClient(TENANT, a.getId())).thenReturn(List.of());
        Overview o = service.overview(TENANT, a.getId(), TODAY);
        assertThat(o.openDeadlines()).isZero();
        assertThat(o.setup()).hasSize(5);
        assertThat(o.setupDone()).isZero();
        assertThat(o.nextBilling()).isNull();
    }
}
