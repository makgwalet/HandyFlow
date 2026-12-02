package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClient;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyInvoice;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyPlacement;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRequisition;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyClientRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyInvoiceRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyPlacementRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyRequisitionRepository;
import za.co.handyflow.platform.recruitmentagency.dto.ClientPlacementDtos.ClientPlacementRow;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RecruitmentAgencyClientPlacementsServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID clientId = UUID.randomUUID();
    private RecAgencyClientRepository clients;
    private RecAgencyPlacementRepository placements;
    private RecAgencyRequisitionRepository requisitions;
    private RecAgencyCandidateRepository candidates;
    private RecAgencyInvoiceRepository invoices;
    private RecruitmentAgencyClientPlacementsService service;

    @BeforeEach
    void setUp() {
        clients = mock(RecAgencyClientRepository.class);
        placements = mock(RecAgencyPlacementRepository.class);
        requisitions = mock(RecAgencyRequisitionRepository.class);
        candidates = mock(RecAgencyCandidateRepository.class);
        invoices = mock(RecAgencyInvoiceRepository.class);
        service = new RecruitmentAgencyClientPlacementsService(clients, placements, requisitions, candidates, invoices);
        when(clients.findActiveById(tenant.getValue(), clientId)).thenReturn(Optional.of(mock(RecAgencyClient.class)));
        when(requisitions.findAllForTenant(tenant.getValue())).thenReturn(List.of());
        when(invoices.findAllForTenant(tenant.getValue())).thenReturn(List.of());
    }

    private RecAgencyPlacement placement(UUID client, UUID requisition, UUID candidate, Instant created) {
        RecAgencyPlacement p = mock(RecAgencyPlacement.class);
        when(p.getId()).thenReturn(UUID.randomUUID());
        when(p.getClientId()).thenReturn(client);
        when(p.getRequisitionId()).thenReturn(requisition);
        when(p.getCandidateId()).thenReturn(candidate);
        when(p.getCreatedAt()).thenReturn(created);
        when(p.getStage()).thenReturn("PLACED");
        return p;
    }

    private RecAgencyInvoice invoice(UUID placementId, String total, String credited, String paid) {
        RecAgencyInvoice i = mock(RecAgencyInvoice.class);
        when(i.getId()).thenReturn(UUID.randomUUID());
        when(i.getClientId()).thenReturn(clientId);
        when(i.getPlacementId()).thenReturn(placementId);
        when(i.getInvoiceNumber()).thenReturn("RAI00001");
        when(i.getStatus()).thenReturn("SENT");
        when(i.getTotal()).thenReturn(new BigDecimal(total));
        when(i.getCreditedAmount()).thenReturn(new BigDecimal(credited));
        when(i.getAmountPaid()).thenReturn(new BigDecimal(paid));
        return i;
    }

    @Test
    void aClientOfAnotherCompanyIsNotFound() {
        when(clients.findActiveById(tenant.getValue(), clientId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.forClient(tenant, clientId)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aClientWithNoPlacementsGetsAnEmptyList() {
        when(placements.findAllForTenant(tenant.getValue())).thenReturn(List.of());
        assertThat(service.forClient(tenant, clientId)).isEmpty();
    }

    @Test
    void onlyThisClientsPlacementsAreListedNewestFirstWithRoleCandidateAndInvoice() {
        UUID roleId = UUID.randomUUID();
        UUID janeId = UUID.randomUUID();
        UUID sipoId = UUID.randomUUID();
        RecAgencyPlacement older = placement(clientId, roleId, janeId, Instant.parse("2026-08-01T10:00:00Z"));
        RecAgencyPlacement newer = placement(clientId, roleId, sipoId, Instant.parse("2026-09-01T10:00:00Z"));
        RecAgencyPlacement other = placement(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-10-01T10:00:00Z"));
        when(placements.findAllForTenant(tenant.getValue())).thenReturn(List.of(older, other, newer));

        RecAgencyRequisition role = mock(RecAgencyRequisition.class);
        when(role.getId()).thenReturn(roleId);
        when(role.getClientId()).thenReturn(clientId);
        when(role.getTitle()).thenReturn("Fleet Manager");
        when(requisitions.findAllForTenant(tenant.getValue())).thenReturn(List.of(role));

        RecAgencyCandidate jane = mock(RecAgencyCandidate.class);
        when(jane.getFullName()).thenReturn("Jane Mokoena");
        RecAgencyCandidate sipo = mock(RecAgencyCandidate.class);
        when(sipo.getFullName()).thenReturn("Sipho Dlamini");
        when(candidates.findByTenantAndId(tenant.getValue(), janeId)).thenReturn(Optional.of(jane));
        when(candidates.findByTenantAndId(tenant.getValue(), sipoId)).thenReturn(Optional.of(sipo));
        when(invoices.findAllForTenant(tenant.getValue())).thenReturn(List.of(invoice(older.getId(), "1000.00", "100.00", "400.00")));

        List<ClientPlacementRow> rows = service.forClient(tenant, clientId);

        assertThat(rows).extracting(ClientPlacementRow::candidateName).containsExactly("Sipho Dlamini", "Jane Mokoena");
        assertThat(rows).extracting(ClientPlacementRow::roleTitle).containsOnly("Fleet Manager");
        assertThat(rows.get(0).invoiceNumber()).isNull();
        assertThat(rows.get(0).outstanding()).isNull();
        assertThat(rows.get(1).invoiceNumber()).isEqualTo("RAI00001");
        assertThat(rows.get(1).outstanding()).isEqualByComparingTo("500.00");
    }

    @Test
    void aCandidateWhoWasErasedStillShowsAsARemovedCandidate() {
        UUID gone = UUID.randomUUID();
        when(placements.findAllForTenant(tenant.getValue())).thenReturn(List.of(placement(clientId, UUID.randomUUID(), gone, Instant.now())));
        when(candidates.findByTenantAndId(tenant.getValue(), gone)).thenReturn(Optional.empty());
        assertThat(service.forClient(tenant, clientId).get(0).candidateName()).isEqualTo("Removed candidate");
    }

    @Test
    void whatIsOwedIsTheTotalLessCreditsAndPaymentsAndNeverNegative() {
        assertThat(RecruitmentAgencyClientPlacementsService.outstanding(invoice(UUID.randomUUID(), "1000.00", "0.00", "250.00"))).isEqualByComparingTo("750.00");
        assertThat(RecruitmentAgencyClientPlacementsService.outstanding(invoice(UUID.randomUUID(), "1000.00", "600.00", "600.00"))).isEqualByComparingTo("0");
        assertThat(RecruitmentAgencyClientPlacementsService.outstanding(null)).isNull();
    }
}
