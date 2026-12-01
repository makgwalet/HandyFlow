package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.complianceservices.application.internal.CompliancePortalDataService.Scope;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTender;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderApproval;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderRequirement;
import za.co.handyflow.platform.complianceservices.domain.model.CompliancePortalGrant;
import za.co.handyflow.platform.complianceservices.domain.repository.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The client's approval flow against in-memory stand-ins. Not run when written; the first Maven run is the check. */
@ExtendWith(MockitoExtension.class)
class ClientTenderApprovalServiceTest {

    @Mock private ClientTenderRepository tenders;
    @Mock private ClientTenderApprovalRepository approvals;
    @Mock private ClientTenderRequirementRepository requirements;
    @Mock private ClientTenderPersonnelRepository personnel;
    @Mock private ClientTenderPricingRepository pricing;
    @Mock private ClientTenderPricingLineRepository pricingLines;
    @Mock private CompliancePortalDataService portalData;
    @Mock private CompliancePortalGrantRepository grants;
    @Mock private PortalUserRepository portalUsers;
    @Mock private ClientTenderPricingService pricingService;
    @Mock private AuditTrailFacade trail;

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID clientId = UUID.randomUUID(), tenderId = UUID.randomUUID(), portalUserId = UUID.randomUUID();
    private final List<ClientTenderApproval> stored = new ArrayList<>();
    private final List<ClientTenderRequirement> reqs = new ArrayList<>();
    private ClientTender tender;
    private CompliancePortalGrant grant;
    private ClientTenderApprovalService service;

    @BeforeEach
    void setUp() {
        tender = mock(ClientTender.class);
        lenient().when(tender.getId()).thenReturn(tenderId);
        lenient().when(tender.getClientId()).thenReturn(clientId);
        lenient().when(tender.getStatus()).thenReturn("READY_TO_SUBMIT");
        lenient().when(tender.isClientApprovalRequired()).thenReturn(true);
        lenient().when(tender.isPreparing()).thenReturn(true);
        lenient().when(tender.getName()).thenReturn("Road maintenance");
        lenient().when(tenders.findByIdForTenant(tenant, tenderId)).thenReturn(Optional.of(tender));

        lenient().when(requirements.findByTender(tenant, tenderId)).thenAnswer(i -> List.copyOf(reqs));
        lenient().when(personnel.findByTender(tenant, tenderId)).thenReturn(List.of());
        lenient().when(pricing.findByTender(tenant, tenderId)).thenReturn(Optional.empty());
        lenient().when(pricingLines.findByTender(tenant, tenderId)).thenReturn(List.of());
        lenient().when(approvals.findByTender(tenant, tenderId)).thenAnswer(i -> {
            List<ClientTenderApproval> copy = new ArrayList<>(stored);
            java.util.Collections.reverse(copy);
            return copy;
        });
        lenient().when(approvals.save(any(ClientTenderApproval.class))).thenAnswer(i -> {
            ClientTenderApproval a = i.getArgument(0);
            if (!stored.contains(a)) stored.add(a);
            return a;
        });

        Scope scope = new Scope(tenant, clientId);
        lenient().when(portalData.scopesOf(portalUserId)).thenReturn(List.of(scope));
        lenient().when(portalData.resolveScope(portalUserId, null)).thenReturn(scope);
        grant = CompliancePortalGrant.invite(tenant.getValue(), clientId, "owner@client.co.za", UUID.randomUUID(), java.time.Instant.now());
        grant.accept(portalUserId, java.time.Instant.now());
        lenient().when(grants.findActiveForUser(portalUserId)).thenAnswer(i -> List.of(grant));
        PortalUser user = mock(PortalUser.class);
        lenient().when(user.getFullName()).thenReturn("Thandi Client");
        lenient().when(user.getEmail()).thenReturn("owner@client.co.za");
        lenient().when(portalUsers.findById(portalUserId)).thenReturn(Optional.of(user));

        service = new ClientTenderApprovalService(tenders, approvals, requirements, personnel, pricing, pricingLines, portalData, grants, portalUsers,
                pricingService, new ClientTenderAuditLog(trail));
    }

    private ClientTenderRequirement requirement(String status) {
        ClientTenderRequirement r = mock(ClientTenderRequirement.class);
        lenient().when(r.getId()).thenReturn(UUID.randomUUID());
        lenient().when(r.getDescription()).thenReturn("Tax clearance");
        lenient().when(r.getStatus()).thenReturn(status);
        return r;
    }

    @Test
    @DisplayName("someone who is not the authorised representative cannot approve")
    void notRepresentative() {
        assertThatThrownBy(() -> service.decide(portalUserId, tenderId, true, null)).isInstanceOf(HandyFlowException.class).hasMessageContaining("authorised representative");
        assertThat(stored).isEmpty();
    }

    @Test
    @DisplayName("the authorised representative approves; the record names them and the gate clears")
    void representativeApproves() {
        grant.setAuthorisedRepresentative(true);
        var view = service.decide(portalUserId, tenderId, true, "Happy with the price");

        assertThat(view.approvalState()).isEqualTo("APPROVED");
        assertThat(stored).hasSize(1);
        assertThat(stored.get(0).getDecidedByName()).isEqualTo("Thandi Client");
        assertThat(stored.get(0).getDecidedByEmail()).isEqualTo("owner@client.co.za");
        assertThat(service.blockers(tenant, tender)).isEmpty();
        assertThat(service.submittedRecord(tenant, tenderId)).containsKeys("clientApprovalId", "clientApprovedBy", "clientApprovedVersion");
    }

    @Test
    @DisplayName("with no approval the tender cannot be submitted")
    void noApprovalBlocks() {
        assertThat(service.blockers(tenant, tender)).hasSize(1).first().asString().contains("has not approved");
    }

    @Test
    @DisplayName("changing the tender after the client approved ends the approval, and the history says why")
    void changeEndsApproval() {
        grant.setAuthorisedRepresentative(true);
        service.decide(portalUserId, tenderId, true, null);
        reqs.add(requirement("MET"));     // a requirement was added after the client approved

        assertThat(service.blockers(tenant, tender)).hasSize(1).first().asString().contains("no longer applies");
        assertThat(stored.get(0).getStatus()).isEqualTo(ClientTenderApproval.INVALIDATED);
        assertThat(stored.get(0).getInvalidatedReason()).contains("changed after the client approved");
        assertThat(service.status(tenant, tenderId).state()).isEqualTo("INVALIDATED");
    }

    @Test
    @DisplayName("the client can approve again after a change, and the new approval clears the gate")
    void approveAgainAfterChange() {
        grant.setAuthorisedRepresentative(true);
        service.decide(portalUserId, tenderId, true, null);
        reqs.add(requirement("MET"));
        service.decide(portalUserId, tenderId, true, null);

        assertThat(service.blockers(tenant, tender)).isEmpty();
        assertThat(stored).hasSize(2);
    }

    @Test
    @DisplayName("approving a tender that is already approved as it stands is refused")
    void alreadyApproved() {
        grant.setAuthorisedRepresentative(true);
        service.decide(portalUserId, tenderId, true, null);
        assertThatThrownBy(() -> service.decide(portalUserId, tenderId, true, null)).isInstanceOf(HandyFlowException.class).hasMessageContaining("already approved");
    }

    @Test
    @DisplayName("a rejection needs a reason, blocks the gate, and ends an approval in force")
    void rejection() {
        grant.setAuthorisedRepresentative(true);
        service.decide(portalUserId, tenderId, true, null);
        assertThatThrownBy(() -> service.decide(portalUserId, tenderId, false, "no")).isInstanceOf(HandyFlowException.class);

        var view = service.decide(portalUserId, tenderId, false, "The price is higher than we agreed");
        assertThat(view.approvalState()).isEqualTo("REJECTED");
        assertThat(service.blockers(tenant, tender)).hasSize(1).first().asString().contains("rejected");
        assertThat(stored.get(0).getStatus()).isEqualTo(ClientTenderApproval.INVALIDATED);
    }

    @Test
    @DisplayName("a tender still being prepared is not offered for approval")
    void notReadyYet() {
        grant.setAuthorisedRepresentative(true);
        when(tender.getStatus()).thenReturn("IN_PREPARATION");
        assertThatThrownBy(() -> service.decide(portalUserId, tenderId, true, null)).isInstanceOf(HandyFlowException.class).hasMessageContaining("not ready");
    }

    @Test
    @DisplayName("a tender that belongs to another client is not found")
    void otherClientsTender() {
        grant.setAuthorisedRepresentative(true);
        when(tender.getClientId()).thenReturn(UUID.randomUUID());
        assertThatThrownBy(() -> service.decide(portalUserId, tenderId, true, null)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("an administrator can switch the client's approval off with a reason, and nothing blocks then")
    void switchedOff() {
        when(tender.isClientApprovalRequired()).thenReturn(false);
        assertThat(service.blockers(tenant, tender)).isEmpty();
        when(tender.isClientApprovalRequired()).thenReturn(true);
        assertThatThrownBy(() -> service.setRequired(tenant, tenderId, false, "short", UUID.randomUUID())).isInstanceOf(HandyFlowException.class);
    }
}
