package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Considering candidates for a role: company isolation, the stage rules, and submitting through the agency's checks. */
class RecruitmentAgencyApplicationServiceTest {

    private final RecAgencyApplicationRepository applications = mock(RecAgencyApplicationRepository.class);
    private final RecAgencyRequisitionRepository requisitions = mock(RecAgencyRequisitionRepository.class);
    private final RecAgencyCandidateRepository candidates = mock(RecAgencyCandidateRepository.class);
    private final RecAgencyPlacementRepository placements = mock(RecAgencyPlacementRepository.class);
    private final RecruitmentAgencyService agency = mock(RecruitmentAgencyService.class);

    private final UUID tenantUuid = UUID.randomUUID();
    private final TenantId tenant = TenantId.of(tenantUuid);
    private final UUID user = UUID.randomUUID(), clientId = UUID.randomUUID(), requisitionId = UUID.randomUUID();
    private RecruitmentAgencyApplicationService service;
    private RecAgencyRequisition requisition;
    private RecAgencyCandidate candidate;

    @BeforeEach
    void setUp() {
        service = new RecruitmentAgencyApplicationService(applications, requisitions, candidates, placements, agency);
        requisition = RecAgencyRequisition.create(tenantUuid, clientId, "REQ0001", "Accountant", null, null, null, null, null, null);
        candidate = RecAgencyCandidate.create(tenantUuid, "Jane Mokoena", "jane@example.com", null, "Accountant", null, null, null);
        when(requisitions.findByTenantAndId(eq(tenantUuid), any())).thenReturn(Optional.of(requisition));
        when(candidates.findByTenantAndId(eq(tenantUuid), any())).thenReturn(Optional.of(candidate));
        when(candidates.findById(any())).thenReturn(Optional.of(candidate));
    }

    private static void refused(Runnable r, String code) {
        assertThatThrownBy(r::run).isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    private RecAgencyApplication existing(String stage) {
        RecAgencyApplication a = RecAgencyApplication.create(tenantUuid, requisition.getId(), candidate.getId(), null, user);
        if (!"APPLIED".equals(stage)) {
            if ("SHORTLISTED".equals(stage)) { a.moveTo("SCREENING", null); a.moveTo("SHORTLISTED", null); }
            else a.moveTo(stage, "reason");
        }
        when(applications.findByTenantAndId(tenantUuid, a.getId())).thenReturn(Optional.of(a));
        return a;
    }

    @Test
    void addingACandidateStartsThemAtApplied() {
        ApplicationResponse r = service.add(tenant, requisition.getId(), new AddApplicationRequest(candidate.getId(), "referral"), user);
        assertThat(r.stage()).isEqualTo("APPLIED");
        assertThat(r.source()).isEqualTo("REFERRAL");
        assertThat(r.candidateName()).isEqualTo("Jane Mokoena");
        verify(applications).save(any(RecAgencyApplication.class));
    }

    @Test
    void theSameCandidateCannotBeAddedTwiceOrAfterBeingSubmitted() {
        when(applications.existsByRequisitionIdAndCandidateId(any(), any())).thenReturn(true);
        refused(() -> service.add(tenant, requisition.getId(), new AddApplicationRequest(candidate.getId(), null), user), "ALREADY_APPLIED");
        when(applications.existsByRequisitionIdAndCandidateId(any(), any())).thenReturn(false);
        when(placements.existsByRequisitionIdAndCandidateId(any(), any())).thenReturn(true);
        refused(() -> service.add(tenant, requisition.getId(), new AddApplicationRequest(candidate.getId(), null), user), "ALREADY_APPLIED");
        verify(applications, never()).save(any());
    }

    @Test
    void aClosedRoleADoNotContactCandidateAndAnUnknownSourceAreRefused() {
        candidate.markDoNotContact();
        refused(() -> service.add(tenant, requisition.getId(), new AddApplicationRequest(candidate.getId(), null), user), "CANDIDATE_DO_NOT_CONTACT");
        refused(() -> service.add(tenant, requisition.getId(), new AddApplicationRequest(candidate.getId(), "TELEPATHY"), user), "INVALID_SOURCE");
        requisition.cancel();
        refused(() -> service.add(tenant, requisition.getId(), new AddApplicationRequest(candidate.getId(), null), user), "REQUISITION_NOT_OPEN");
        verify(applications, never()).save(any());
    }

    @Test
    void aRoleOrCandidateOfAnotherCompanyIsNotFound() {
        when(requisitions.findByTenantAndId(any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.list(tenant, requisitionId)).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.add(tenant, requisitionId, new AddApplicationRequest(candidate.getId(), null), user))
                .isInstanceOf(ResourceNotFoundException.class);
        when(requisitions.findByTenantAndId(eq(tenantUuid), any())).thenReturn(Optional.of(requisition));
        when(candidates.findByTenantAndId(any(), any())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.add(tenant, requisition.getId(), new AddApplicationRequest(UUID.randomUUID(), null), user))
                .isInstanceOf(ResourceNotFoundException.class);
        verify(applications, never()).save(any());
    }

    @Test
    void anApplicationOfAnotherCompanyIsNotFound() {
        UUID id = UUID.randomUUID();
        when(applications.findByTenantAndId(tenantUuid, id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.screen(tenant, id, new ScreenApplicationRequest(3, "ok"))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.move(tenant, id, new MoveApplicationRequest("SCREENING", null))).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.submit(tenant, id, user)).isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(agency);
    }

    @Test
    void screeningKeepsTheScoreAndNotesAndRefusesABadScore() {
        RecAgencyApplication a = existing("APPLIED");
        ApplicationResponse r = service.screen(tenant, a.getId(), new ScreenApplicationRequest(4, "Strong on IFRS"));
        assertThat(r.screeningScore()).isEqualTo(4);
        assertThat(r.screeningNotes()).isEqualTo("Strong on IFRS");
        refused(() -> service.screen(tenant, a.getId(), new ScreenApplicationRequest(9, null)), "INVALID_SCORE");
    }

    @Test
    void movingFollowsTheRulesAndRejectingKeepsTheReason() {
        RecAgencyApplication a = existing("APPLIED");
        refused(() -> service.move(tenant, a.getId(), new MoveApplicationRequest("SHORTLISTED", null)), "INVALID_MOVE");
        refused(() -> service.move(tenant, a.getId(), new MoveApplicationRequest("SUBMITTED", null)), "USE_SUBMIT");
        refused(() -> service.move(tenant, a.getId(), new MoveApplicationRequest("REJECTED", " ")), "REASON_REQUIRED");
        assertThat(service.move(tenant, a.getId(), new MoveApplicationRequest("SCREENING", null)).stage()).isEqualTo("SCREENING");
        ApplicationResponse rejected = service.move(tenant, a.getId(), new MoveApplicationRequest("REJECTED", "Not enough experience"));
        assertThat(rejected.rejectionReason()).isEqualTo("Not enough experience");
        refused(() -> service.move(tenant, a.getId(), new MoveApplicationRequest("SCREENING", null)), "APPLICATION_FINISHED");
    }

    @Test
    void submittingAShortlistedCandidateCreatesThePlacementAndLinksIt() {
        RecAgencyApplication a = existing("SHORTLISTED");
        UUID placementId = UUID.randomUUID();
        when(agency.submitCandidate(eq(tenant), eq(requisition.getId()), any(SubmitCandidateRequest.class), eq(user)))
                .thenReturn(new PlacementResponse(placementId, requisition.getId(), "Accountant", candidate.getId(), "Jane", clientId,
                        "SUBMITTED", null, null, null, null, null, Instant.now(), true, true, null, null));
        ApplicationResponse r = service.submit(tenant, a.getId(), user);
        assertThat(r.stage()).isEqualTo("SUBMITTED");
        assertThat(r.placementId()).isEqualTo(placementId);
        verify(agency).submitCandidate(eq(tenant), eq(requisition.getId()), argThat(q -> candidate.getId().equals(q.candidateId())), eq(user));
    }

    @Test
    void anApplicationNotYetShortlistedIsNeverSubmitted() {
        RecAgencyApplication a = existing("SCREENING");
        refused(() -> service.submit(tenant, a.getId(), user), "NOT_SHORTLISTED");
        verifyNoInteractions(agency);
    }

    @Test
    void ifTheAgencyChecksRefuseTheApplicationStaysShortlisted() {
        RecAgencyApplication a = existing("SHORTLISTED");
        when(agency.submitCandidate(any(), any(), any(), any()))
                .thenThrow(new HandyFlowException("no consent", org.springframework.http.HttpStatus.CONFLICT, "CONSENT_REQUIRED"));
        refused(() -> service.submit(tenant, a.getId(), user), "CONSENT_REQUIRED");
        assertThat(a.getStage()).isEqualTo("SHORTLISTED");
        assertThat(a.getPlacementId()).isNull();
        verify(applications, never()).save(any());
    }

    @Test
    void listingShowsEachCandidatesName() {
        RecAgencyApplication a = existing("APPLIED");
        when(applications.findForRequisition(tenantUuid, requisition.getId())).thenReturn(List.of(a));
        assertThat(service.list(tenant, requisition.getId())).extracting(ApplicationResponse::candidateName).containsExactly("Jane Mokoena");
    }
}
