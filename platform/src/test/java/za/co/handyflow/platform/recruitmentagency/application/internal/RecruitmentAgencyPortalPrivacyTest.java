package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.PlacementResponse;
import za.co.handyflow.platform.recruitmentagency.dto.RequisitionResponse;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** What a client sees in the portal: never the agency's internal notes, and only the clients they have an active grant for. */
class RecruitmentAgencyPortalPrivacyTest {

    private final RecPortalAccessGrantRepository grants = mock(RecPortalAccessGrantRepository.class);
    private final RecAgencyClientRepository clients = mock(RecAgencyClientRepository.class);
    private final RecAgencyRequisitionRepository requisitions = mock(RecAgencyRequisitionRepository.class);
    private final RecAgencyPlacementRepository placements = mock(RecAgencyPlacementRepository.class);
    private final RecAgencyCandidateRepository candidates = mock(RecAgencyCandidateRepository.class);
    private final RecAgencyInvoiceRepository invoices = mock(RecAgencyInvoiceRepository.class);
    private final RecruitmentAgencyPortalDataService portal =
            new RecruitmentAgencyPortalDataService(grants, clients, requisitions, placements, candidates, invoices);

    private final UUID portalUser = UUID.randomUUID(), tenant = UUID.randomUUID(), clientId = UUID.randomUUID();

    private void grantAccess() {
        when(grants.findActiveGrant(portalUser, clientId)).thenReturn(Optional.of(mock(RecPortalAccessGrant.class)));
    }

    @Test
    void internalPlacementNotesAreNotSentToTheClient() {
        grantAccess();
        RecAgencyRequisition req = RecAgencyRequisition.create(tenant, clientId, "REQ0001", "Accountant", null, null, null, null, null, null);
        RecAgencyPlacement p = RecAgencyPlacement.create(tenant, req.getId(), UUID.randomUUID(), clientId);
        p.moveToStage("WITHDRAWN", "Requisition filled by another candidate: INTERNAL REASON");
        when(requisitions.findById(req.getId())).thenReturn(Optional.of(req));
        when(placements.findByRequisition(req.getId())).thenReturn(List.of(p));
        when(candidates.findById(any())).thenReturn(Optional.of(
                RecAgencyCandidate.create(tenant, "Jane Mokoena", null, null, null, null, null, null)));

        List<PlacementResponse> out = portal.getMyPlacements(portalUser, clientId, req.getId());

        assertThat(out).hasSize(1);
        assertThat(out.get(0).notes()).isNull();
        assertThat(out.get(0).stage()).isEqualTo("WITHDRAWN");
    }

    @Test
    void internalRequisitionNotesAreNotSentToTheClient() {
        grantAccess();
        RecAgencyRequisition req = RecAgencyRequisition.create(tenant, clientId, "REQ0002", "Driver", null, null, null, null, null, null);
        req.update("Driver", null, null, null, null, null, null, "Client is difficult: INTERNAL NOTE");
        when(clients.findById(clientId)).thenReturn(Optional.empty());
        when(requisitions.findByClient(clientId)).thenReturn(List.of(req));

        List<RequisitionResponse> out = portal.getMyRequisitions(portalUser, clientId);

        assertThat(out).hasSize(1);
        assertThat(out.get(0).notes()).isNull();
    }

    @Test
    void aPortalUserWithoutAGrantGetsNothing() {
        when(grants.findActiveGrant(portalUser, clientId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> portal.getMyRequisitions(portalUser, clientId))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", "NO_ACCESS");
        verifyNoInteractions(requisitions, placements, invoices);
    }

    @Test
    void aRequisitionOfAnotherClientIsNotFoundEvenWithAGrantForThisClient() {
        grantAccess();
        RecAgencyRequisition others = RecAgencyRequisition.create(tenant, UUID.randomUUID(), "REQ0003", "Clerk", null, null, null, null, null, null);
        when(requisitions.findById(others.getId())).thenReturn(Optional.of(others));
        assertThatThrownBy(() -> portal.getMyPlacements(portalUser, clientId, others.getId()))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", "NOT_FOUND");
        verifyNoInteractions(placements);
    }
}
