package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyApplication;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyCandidate;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyMatchMath;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyMatchMath.CandidateFacts;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyMatchMath.RoleFacts;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyPlacement;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencyRequisition;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyApplicationRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyCandidateRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyPlacementRepository;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencyRequisitionRepository;
import za.co.handyflow.platform.recruitmentagency.dto.RoleMatchDtos.RoleMatch;
import za.co.handyflow.platform.recruitmentagency.dto.RoleMatchDtos.RoleMatches;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Suggests candidates for a role. Looks at the most recently updated active candidates (up to
 * {@link #LOOK_AT}), leaves out anyone already on the role, scores the rest with
 * {@link RecAgencyMatchMath} and returns the best few. Nothing is saved: it is a list to choose from.
 */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencyMatchingService {

    static final int LOOK_AT = 2000;
    static final int DEFAULT_LIMIT = 20;
    static final int MAX_LIMIT = 50;
    private static final ZoneId ZONE = ZoneId.of("Africa/Johannesburg");

    private final RecAgencyRequisitionRepository requisitionRepo;
    private final RecAgencyCandidateRepository candidateRepo;
    private final RecAgencyApplicationRepository applicationRepo;
    private final RecAgencyPlacementRepository placementRepo;

    @Transactional(readOnly = true)
    public RoleMatches matchesFor(TenantId tenantId, UUID requisitionId, Integer limit) {
        UUID tenant = tenantId.getValue();
        RecAgencyRequisition role = requisitionRepo.findByTenantAndId(tenant, requisitionId)
                .orElseThrow(() -> new ResourceNotFoundException("Requisition", requisitionId.toString()));
        RoleFacts facts = factsOf(role);
        if (!RecAgencyMatchMath.hasCriteria(facts)) {
            return new RoleMatches(role.getId(), role.getTitle(), false, 0, 0, List.of());
        }

        Set<UUID> onRole = new HashSet<>();
        for (RecAgencyApplication a : applicationRepo.findForRequisition(tenant, requisitionId)) onRole.add(a.getCandidateId());
        for (RecAgencyPlacement p : placementRepo.findByRequisition(requisitionId)) onRole.add(p.getCandidateId());

        LocalDate today = LocalDate.now(ZONE);
        int max = Math.min(Math.max(limit == null ? DEFAULT_LIMIT : limit, 1), MAX_LIMIT);
        List<RecAgencyCandidate> pool = candidateRepo.findActiveForMatching(tenant, PageRequest.of(0, LOOK_AT));
        int already = 0;
        List<RoleMatch> scored = new java.util.ArrayList<>();
        for (RecAgencyCandidate c : pool) {
            if (onRole.contains(c.getId())) { already++; continue; }
            RecAgencyMatchMath.Match m = RecAgencyMatchMath.match(facts, factsOf(c), today);
            scored.add(new RoleMatch(c.getId(), c.getFullName(), c.getCurrentTitle(), c.getCity(), c.getYearsExperience(),
                    c.getNoticePeriod(), c.getSkills(), c.getCvStorageKey() != null || c.getCvEvidenceId() != null, m.score(),
                    m.matchedMust(), m.missingMust(), m.reasons(), m.warnings()));
        }
        scored.sort(Comparator.comparingInt(RoleMatch::score).reversed().thenComparing(RoleMatch::fullName, String.CASE_INSENSITIVE_ORDER));
        List<RoleMatch> top = scored.stream().filter(m -> m.score() > 0).limit(max).toList();
        return new RoleMatches(role.getId(), role.getTitle(), true, pool.size() - already, already, top);
    }

    static RoleFacts factsOf(RecAgencyRequisition r) {
        return new RoleFacts(r.getMustHaveSkills(), r.getNiceToHaveSkills(), r.getMinExperienceYears(), r.getProvince(),
                r.getLocation(), r.getWorkArrangement(), r.getSalaryMax(), r.getSalaryPeriod(), r.getTargetStartDate(),
                r.isForeignNationalsConsidered(), r.getMinQualification());
    }

    static CandidateFacts factsOf(RecAgencyCandidate c) {
        return new CandidateFacts(c.getSkills(), c.getYearsExperience(), c.getCity(), c.getProvince(), c.isWillingToRelocate(),
                c.getNoticePeriod(), c.getExpectedSalary(), c.getWorkAuthorisation(), c.getWorkPermitExpiresOn(), c.getHighestQualification());
    }
}
