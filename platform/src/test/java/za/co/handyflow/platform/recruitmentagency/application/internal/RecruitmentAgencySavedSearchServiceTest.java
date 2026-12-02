package za.co.handyflow.platform.recruitmentagency.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import za.co.handyflow.platform.recruitmentagency.domain.model.RecAgencySavedSearch;
import za.co.handyflow.platform.recruitmentagency.domain.repository.RecAgencySavedSearchRepository;
import za.co.handyflow.platform.recruitmentagency.dto.SavedSearchDtos.SaveSearchRequest;
import za.co.handyflow.platform.recruitmentagency.dto.SavedSearchDtos.SavedSearchResponse;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class RecruitmentAgencySavedSearchServiceTest {

    private final TenantId tenant = TenantId.of(UUID.randomUUID());
    private RecAgencySavedSearchRepository repo;
    private RecruitmentAgencySavedSearchService service;

    @BeforeEach
    void setUp() {
        repo = mock(RecAgencySavedSearchRepository.class);
        service = new RecruitmentAgencySavedSearchService(repo);
        when(repo.findByName(any(), any())).thenReturn(Optional.empty());
    }

    private SaveSearchRequest request(String name, String city, String notice, Integer years, String skills) {
        return new SaveSearchRequest(name, city, "Gauteng", notice, null, years, true, skills);
    }

    @Test
    void aSearchIsSavedWithTheFiltersTidied() {
        SavedSearchResponse r = service.save(tenant, request("  Joburg   bookkeepers ", " Johannesburg ", "ONE_MONTH", 3, "Pastel; Excel, pastel"), null, "Thandi");
        assertThat(r.name()).isEqualTo("Joburg bookkeepers");
        assertThat(r.city()).isEqualTo("Johannesburg");
        assertThat(r.skills()).isEqualTo("Pastel, Excel");
        assertThat(r.minYears()).isEqualTo(3);
        assertThat(r.hasCv()).isTrue();
        assertThat(r.savedBy()).isEqualTo("Thandi");
        verify(repo).save(any(RecAgencySavedSearch.class));
    }

    @Test
    void savingUnderAnExistingNameReplacesIt() {
        RecAgencySavedSearch old = RecAgencySavedSearch.create(tenant.getValue(), "Joburg bookkeepers", null, "Sam");
        when(repo.findByName(tenant.getValue(), "Joburg bookkeepers")).thenReturn(Optional.of(old));
        service.save(tenant, request("Joburg bookkeepers", "Sandton", null, null, null), null, "Thandi");
        ArgumentCaptor<RecAgencySavedSearch> saved = ArgumentCaptor.forClass(RecAgencySavedSearch.class);
        verify(repo).save(saved.capture());
        assertThat(saved.getValue()).isSameAs(old);
        assertThat(old.getCity()).isEqualTo("Sandton");
        verify(repo, never()).countForTenant(any());
    }

    @Test
    void anUnknownNoticePeriodOrEmptySearchIsRefused() {
        assertThatThrownBy(() -> service.save(tenant, request("x", null, "NEXT_TUESDAY", null, null), null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.save(tenant, new SaveSearchRequest("Nothing", null, null, null, null, null, false, null), null, null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("at least one filter");
        verify(repo, never()).save(any());
    }

    @Test
    void aBlankOrVeryLongNameIsRefused() {
        assertThatThrownBy(() -> service.save(tenant, request("   ", "Cape Town", null, null, null), null, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> service.save(tenant, request("a".repeat(61), "Cape Town", null, null, null), null, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theAgencyCannotKeepMoreThanTheLimit() {
        when(repo.countForTenant(tenant.getValue())).thenReturn((long) RecAgencySavedSearch.MAX_PER_AGENCY);
        assertThatThrownBy(() -> service.save(tenant, request("One more", "Durban", null, null, null), null, null)).isInstanceOf(IllegalStateException.class);
        verify(repo, never()).save(any());
    }

    @Test
    void deletingAnotherCompanysSearchIsNotFound() {
        UUID id = UUID.randomUUID();
        when(repo.findByTenantAndId(tenant.getValue(), id)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.delete(tenant, id)).isInstanceOf(ResourceNotFoundException.class);
        verify(repo, never()).delete(any());
    }
}
