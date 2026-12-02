package za.co.handyflow.platform.recruitmentagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencySavedSearch;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencySavedSearchRepository;
import za.co.handyflow.platform.recruitmentagency.dto.CandidatePoolFilter;
import za.co.handyflow.platform.recruitmentagency.dto.SavedSearchDtos.SaveSearchRequest;
import za.co.handyflow.platform.recruitmentagency.dto.SavedSearchDtos.SavedSearchResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Candidate filter sets the whole agency shares. */
@Service
@RequiredArgsConstructor
public class RecruitmentAgencySavedSearchService {

    private final RecAgencySavedSearchRepository repo;

    @Transactional(readOnly = true)
    public List<SavedSearchResponse> list(TenantId tenantId) {
        return repo.findAllForTenant(tenantId.getValue()).stream().map(RecruitmentAgencySavedSearchService::toResponse).toList();
    }

    /** Saves the filters under a name. Using a name that already exists replaces that search, so a set can be kept up to date. */
    @Transactional
    public SavedSearchResponse save(TenantId tenantId, SaveSearchRequest req, UUID userId, String userName) {
        UUID tenant = tenantId.getValue();
        String name = RecAgencySavedSearch.checkName(req.name());
        // The same checks as the pool screen itself: unknown notice periods and silly years are refused.
        CandidatePoolFilter.Cleaned f = new CandidatePoolFilter(null, req.city(), req.province(), req.notice(), req.workAuth(),
                req.minYears(), req.hasCv(), req.skills()).cleaned();
        String skills = f.skillA().isEmpty() ? "" : String.join(", ", java.util.stream.Stream.of(f.skillA(), f.skillB(), f.skillC()).filter(s -> !s.isEmpty()).toList());

        Optional<RecAgencySavedSearch> existing = repo.findByName(tenant, name);
        RecAgencySavedSearch s = existing.orElseGet(() -> RecAgencySavedSearch.create(tenant, name, userId, userName));
        s.setFilters(f.city(), f.province(), f.notice(), f.workAuth(), f.minYears(), !f.hasCv().isEmpty(), skills, userId, userName);
        if (s.isEmpty()) throw new IllegalArgumentException("Choose at least one filter before saving");
        if (existing.isEmpty() && repo.countForTenant(tenant) >= RecAgencySavedSearch.MAX_PER_AGENCY) {
            throw new IllegalStateException("The agency already has " + RecAgencySavedSearch.MAX_PER_AGENCY + " saved searches. Delete one first.");
        }
        repo.save(s);
        return toResponse(s);
    }

    @Transactional
    public void delete(TenantId tenantId, UUID id) {
        RecAgencySavedSearch s = repo.findByTenantAndId(tenantId.getValue(), id)
                .orElseThrow(() -> new ResourceNotFoundException("SavedSearch", id.toString()));
        repo.delete(s);
    }

    static SavedSearchResponse toResponse(RecAgencySavedSearch s) {
        return new SavedSearchResponse(s.getId(), s.getName(), s.getCity(), s.getProvince(), s.getNoticePeriod(), s.getWorkAuth(),
                s.getMinYears(), s.isHasCv(), s.getSkills(), s.getCreatedByName());
    }
}
