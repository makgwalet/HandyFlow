package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.evidence.application.EvidenceFacade;
import za.co.handyflow.platform.recruitmentagency.domain.model.*;
import za.co.handyflow.platform.recruitmentagency.domain.repository.*;
import za.co.handyflow.platform.recruitmentagency.dto.AssessmentDtos.*;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RecruitmentAgencyAssessmentServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID candidateId = UUID.randomUUID(), roleId = UUID.randomUUID();
    private RecAgencyAssessmentRepository assessments;
    private RecAgencyCandidateRepository candidates;
    private RecAgencyRequisitionRepository requisitions;
    private EvidenceFacade evidence;
    private RecAgencyCandidate candidate;
    private RecruitmentAgencyAssessmentService service;

    private AssessmentRequest request(UUID requisitionId) {
        return new AssessmentRequest(requisitionId, "SKILLS_TEST", "Excel test", "TestCo", LocalDate.now(ZoneId.of("Africa/Johannesburg")).minusDays(1),
                "COMPLETED", "PASS", new BigDecimal("42"), new BigDecimal("50"), "Solid");
    }

    @BeforeEach
    void setUp() {
        assessments = mock(RecAgencyAssessmentRepository.class);
        candidates = mock(RecAgencyCandidateRepository.class);
        requisitions = mock(RecAgencyRequisitionRepository.class);
        evidence = mock(EvidenceFacade.class);
        service = new RecruitmentAgencyAssessmentService(assessments, candidates, requisitions, evidence);
        candidate = mock(RecAgencyCandidate.class);
        when(candidate.getStatus()).thenReturn("ACTIVE");
        when(candidates.findByTenantAndId(tenant.getValue(), candidateId)).thenReturn(Optional.of(candidate));
        RecAgencyRequisition role = mock(RecAgencyRequisition.class);
        when(role.getTitle()).thenReturn("Fleet Manager");
        when(requisitions.findByTenantAndId(tenant.getValue(), roleId)).thenReturn(Optional.of(role));
    }

    @Test
    void anAssessmentIsRecordedWithItsPercentageAndWhoRecordedIt() {
        AssessmentResponse r = service.create(tenant, candidateId, request(roleId), UUID.randomUUID(), "Thandi");
        assertThat(r.percent()).isEqualTo(84);
        assertThat(r.roleTitle()).isEqualTo("Fleet Manager");
        assertThat(r.recordedByName()).isEqualTo("Thandi");
        assertThat(r.hasFile()).isFalse();
        verify(assessments).save(any(RecAgencyAssessment.class));
    }

    @Test
    void aRoleThatIsNotThisAgenciesIsRefused() {
        assertThatThrownBy(() -> service.create(tenant, candidateId, request(UUID.randomUUID()), null, null)).isInstanceOf(ResourceNotFoundException.class);
        verify(assessments, never()).save(any());
    }

    @Test
    void anErasedCandidateGetsNoNewAssessments() {
        when(candidate.getStatus()).thenReturn("ERASED");
        assertThatThrownBy(() -> service.create(tenant, candidateId, request(null), null, null)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void anotherAgenciesCandidateOrAssessmentIsNotFound() {
        assertThatThrownBy(() -> service.list(tenant, UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
        assertThatThrownBy(() -> service.update(tenant, UUID.randomUUID(), request(null))).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void erasingClearsTheDetailsAndRemovesTheFile() {
        UUID file = UUID.randomUUID();
        RecAgencyAssessment a = RecAgencyAssessment.record(tenant.getValue(), candidateId, null,
                RecAgencyAssessmentRules.check("PSYCHOMETRIC", "Profile", "Provider", LocalDate.now().minusDays(1), "COMPLETED", "PASS", null, null, "Private", LocalDate.now()), null, null);
        a.attachFile(file, "report.pdf");
        when(assessments.findForCandidate(tenant.getValue(), candidateId)).thenReturn(List.of(a));
        assertThat(service.eraseFor(tenant, candidateId)).isEqualTo(1);
        assertThat(a.getNotes()).isNull();
        assertThat(a.getProvider()).isNull();
        assertThat(a.getFileEvidenceId()).isNull();
        verify(evidence).detachScoped(tenant, "recruitmentagency", "CandidateAssessment", file);
    }

    @Test
    void aFailureRemovingTheFileDoesNotStopTheErasure() {
        UUID file = UUID.randomUUID();
        RecAgencyAssessment a = RecAgencyAssessment.record(tenant.getValue(), candidateId, null,
                RecAgencyAssessmentRules.check("PSYCHOMETRIC", "Profile", null, LocalDate.now().minusDays(1), "COMPLETED", "PASS", null, null, "Private", LocalDate.now()), null, null);
        a.attachFile(file, "report.pdf");
        when(assessments.findForCandidate(tenant.getValue(), candidateId)).thenReturn(List.of(a));
        doThrow(new RuntimeException("storage down")).when(evidence).detachScoped(any(), any(), any(), any());
        assertThat(service.eraseFor(tenant, candidateId)).isEqualTo(1);
        assertThat(a.getNotes()).isNull();
    }
}
