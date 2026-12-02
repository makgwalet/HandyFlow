package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClient;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyClientContact;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyProfile;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRequisition;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.RequisitionBriefDtos.BriefRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSequenceService;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Saving a role with its full brief, and what happens to flagged advert wording. */
class RecruitmentAgencyRequisitionBriefServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private RecAgencyRequisitionRepository requisitions;
    private RecAgencyClientContactRepository contacts;
    private RecAgencyProfileRepository profiles;
    private RecruitmentAgencyRequisitionBriefService service;
    private RecAgencyClient client;

    @BeforeEach
    void setUp() {
        requisitions = mock(RecAgencyRequisitionRepository.class);
        RecAgencyClientRepository clients = mock(RecAgencyClientRepository.class);
        contacts = mock(RecAgencyClientContactRepository.class);
        profiles = mock(RecAgencyProfileRepository.class);
        RecAgencyPlacementRepository placements = mock(RecAgencyPlacementRepository.class);
        TenantSequenceService sequence = mock(TenantSequenceService.class);
        service = new RecruitmentAgencyRequisitionBriefService(requisitions, clients, contacts, profiles, placements, sequence);

        client = RecAgencyClient.create(tenant.getValue(), "Acme Logistics", null, null, null, 60, null, null, null);
        when(clients.findActiveById(eq(tenant.getValue()), eq(client.getId()))).thenReturn(Optional.of(client));
        when(sequence.nextValue(any(TenantId.class), anyString())).thenReturn(7L);
        when(placements.findByRequisition(any())).thenReturn(List.of());
        when(requisitions.save(any())).thenAnswer(i -> i.getArgument(0));
        RecAgencyProfile profile = RecAgencyProfile.create(tenant.getValue(), "Talent Partners");
        profile.setPeaRegistrationNumber("PEA-1");
        when(profiles.findByTenantId(tenant.getValue())).thenReturn(Optional.of(profile));
    }

    private BriefRequest req(String description, boolean confirmed, UUID contactId) {
        return new BriefRequest(client.getId(), "Accountant", description, new BigDecimal("30000"), new BigDecimal("40000"), "Sandton",
                "PERMANENT", null, null, "BCom", "Excel", null, 3, "BCom", "MONTH", "Medical aid", "HYBRID", "Gauteng", null, 2, contactId, null, 3,
                "Finance Manager", "08:00-17:00", false, null, null, null, true, confirmed);
    }

    @Test
    void aCleanRoleIsSavedWithItsBriefAndNumber() {
        var r = service.create(tenant, req("Run the month end close and report to the finance manager.", false, null), "Sam");
        assertThat(r.requisition().requisitionNumber()).isEqualTo("REQ0007");
        assertThat(r.requisition().clientName()).isEqualTo("Acme Logistics");
        assertThat(r.brief().headcount()).isEqualTo(2);
        assertThat(r.brief().workArrangement()).isEqualTo("HYBRID");
        assertThat(r.brief().probationMonths()).isEqualTo(3);
        assertThat(r.check().hasBlocks()).isFalse();
        assertThat(r.wordingConfirmedBy()).isNull();
        assertThat(r.advertPreview()).contains("Accountant").contains("PEA-1");
        verify(requisitions).save(any(RecAgencyRequisition.class));
    }

    @Test
    void flaggedWordingIsNotSavedUntilSomeoneConfirmsIt() {
        assertThatThrownBy(() -> service.create(tenant, req("Female candidates only", false, null), "Sam"))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("ADVERT_WORDING"))
                .hasMessageContaining("may be unlawful").hasMessageContaining("confirm");
        verify(requisitions, never()).save(any());
    }

    @Test
    void confirmedWordingIsSavedAndWhoConfirmedIsRecorded() {
        var r = service.create(tenant, req("Female candidates only", true, null), "Sam");
        assertThat(r.check().hasBlocks()).isTrue();
        assertThat(r.wordingConfirmedBy()).isEqualTo("Sam");
        assertThat(r.wordingConfirmedAt()).isNotNull();
    }

    @Test
    void cleaningTheWordingLaterClearsTheEarlierConfirmation() {
        RecAgencyRequisition existing = RecAgencyRequisition.create(tenant.getValue(), client.getId(), "REQ0001", "Accountant", "Female candidates only",
                null, null, null, "PERMANENT", null);
        existing.recordWordingConfirmation("Sam");
        when(requisitions.findByTenantAndId(tenant.getValue(), existing.getId())).thenReturn(Optional.of(existing));
        var r = service.update(tenant, existing.getId(), req("Run the month end close and report to the finance manager.", false, null), "Lee");
        assertThat(r.wordingConfirmedBy()).isNull();
        assertThat(existing.getWordingConfirmedBy()).isNull();
    }

    @Test
    void aHiringContactMustBelongToTheClient() {
        UUID other = UUID.randomUUID();
        when(contacts.findForClientById(tenant.getValue(), client.getId(), other)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.create(tenant, req("Run the month end close.", false, other), "Sam"))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CONTACT_NOT_FOUND"));

        RecAgencyClientContact mine = RecAgencyClientContact.create(tenant.getValue(), client.getId(), "Pat", null, null, null, "HIRING_MANAGER", true, false);
        when(contacts.findForClientById(tenant.getValue(), client.getId(), mine.getId())).thenReturn(Optional.of(mine));
        assertThat(service.create(tenant, req("Run the month end close.", false, mine.getId()), "Sam").brief().hiringContactId()).isEqualTo(mine.getId());
    }

    @Test
    void aRoleNeedsAClient() {
        BriefRequest noClient = new BriefRequest(null, "Accountant", null, null, null, null, "PERMANENT", null, null, null, null, null, null, null, "MONTH",
                null, null, null, null, 1, null, null, null, null, null, false, null, null, null, true, false);
        assertThatThrownBy(() -> service.create(tenant, noClient, "Sam"))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("CLIENT_REQUIRED"));
    }

    @Test
    void theCheckNeverSavesAnything() {
        var c = service.check(tenant, req("Only affirmative action candidates", false, null), null);
        assertThat(c.check().hasBlocks()).isTrue();
        verify(requisitions, never()).save(any());
    }
}
