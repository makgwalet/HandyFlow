package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyApplication;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRequisition;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyApplicationRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyPlacementRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyRequisitionRepository;
import za.co.handyflow.platform.recruitmentagency.dto.RoleMatchDtos.RoleMatches;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RecruitmentAgencyMatchingServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private final UUID roleId = UUID.randomUUID();
    private RecAgencyRequisitionRepository requisitions;
    private RecAgencyCandidateRepository candidates;
    private RecAgencyApplicationRepository applications;
    private RecAgencyPlacementRepository placements;
    private RecruitmentAgencyMatchingService service;

    @BeforeEach
    void setUp() {
        requisitions = mock(RecAgencyRequisitionRepository.class);
        candidates = mock(RecAgencyCandidateRepository.class);
        applications = mock(RecAgencyApplicationRepository.class);
        placements = mock(RecAgencyPlacementRepository.class);
        service = new RecruitmentAgencyMatchingService(requisitions, candidates, applications, placements);
        when(applications.findForRequisition(tenant.getValue(), roleId)).thenReturn(List.of());
        when(placements.findByRequisition(roleId)).thenReturn(List.of());
    }

    private RecAgencyRequisition role(String mustHave) {
        RecAgencyRequisition r = mock(RecAgencyRequisition.class);
        when(r.getId()).thenReturn(roleId);
        when(r.getTitle()).thenReturn("Accountant");
        when(r.getMustHaveSkills()).thenReturn(mustHave);
        when(r.getMinExperienceYears()).thenReturn(null); // a plain mock would answer 0 for a missing number
        when(r.isForeignNationalsConsidered()).thenReturn(true);
        when(requisitions.findByTenantAndId(tenant.getValue(), roleId)).thenReturn(Optional.of(r));
        return r;
    }

    private RecAgencyCandidate person(String name, String skills) {
        RecAgencyCandidate c = mock(RecAgencyCandidate.class);
        when(c.getId()).thenReturn(UUID.randomUUID());
        when(c.getFullName()).thenReturn(name);
        when(c.getSkills()).thenReturn(skills);
        when(c.getYearsExperience()).thenReturn(null);
        when(c.getWorkAuthorisation()).thenReturn("SA_CITIZEN");
        return c;
    }

    @Test
    void aRoleOfAnotherCompanyIsNotFound() {
        when(requisitions.findByTenantAndId(tenant.getValue(), roleId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.matchesFor(tenant, roleId, null)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    void aRoleWithNothingToMatchOnReturnsNoListAndSaysSo() {
        role(null);
        RoleMatches m = service.matchesFor(tenant, roleId, null);
        assertThat(m.hasCriteria()).isFalse();
        assertThat(m.matches()).isEmpty();
    }

    @Test
    void bestMatchComesFirstAndPeopleWithNoMatchAreLeftOut() {
        role("Excel, Pastel");
        RecAgencyCandidate both = person("Both", "Excel, Pastel");
        RecAgencyCandidate one = person("One", "Excel");
        RecAgencyCandidate none = person("None", "Welding");
        when(candidates.findActiveForMatching(any(), any())).thenReturn(List.of(none, one, both));
        RoleMatches m = service.matchesFor(tenant, roleId, null);
        assertThat(m.matches()).extracting("fullName").containsExactly("Both", "One");
        assertThat(m.matches().get(0).score()).isEqualTo(100);
        assertThat(m.matches().get(1).missingMust()).containsExactly("Pastel");
    }

    @Test
    void peopleAlreadyOnTheRoleAreNotSuggestedAgain() {
        role("Excel");
        RecAgencyCandidate on = person("Already", "Excel");
        RecAgencyCandidate fresh = person("Fresh", "Excel");
        RecAgencyApplication app = mock(RecAgencyApplication.class);
        when(app.getCandidateId()).thenReturn(on.getId());
        when(applications.findForRequisition(tenant.getValue(), roleId)).thenReturn(List.of(app));
        when(candidates.findActiveForMatching(any(), any())).thenReturn(List.of(on, fresh));
        RoleMatches m = service.matchesFor(tenant, roleId, null);
        assertThat(m.matches()).extracting("fullName").containsExactly("Fresh");
        assertThat(m.alreadyOnRole()).isEqualTo(1);
    }

    @Test
    void theListIsCappedAtTheLimitAskedForAndNeverAbove50() {
        role("Excel");
        List<RecAgencyCandidate> many = new java.util.ArrayList<>();
        for (int i = 0; i < 80; i++) many.add(person(String.format("P%02d", i), "Excel"));
        when(candidates.findActiveForMatching(any(), any())).thenReturn(many);
        assertThat(service.matchesFor(tenant, roleId, 5).matches()).hasSize(5);
        assertThat(service.matchesFor(tenant, roleId, 500).matches()).hasSize(50);
        assertThat(service.matchesFor(tenant, roleId, null).matches()).hasSize(20);
    }
}
