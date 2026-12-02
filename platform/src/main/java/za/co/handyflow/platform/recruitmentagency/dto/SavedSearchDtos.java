package za.co.handyflow.platform.recruitmentagency.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public final class SavedSearchDtos {
    private SavedSearchDtos() {}

    public record SaveSearchRequest(@NotBlank String name, String city, String province, String notice, String workAuth,
                                    Integer minYears, boolean hasCv, String skills) {}

    public record SavedSearchResponse(UUID id, String name, String city, String province, String notice, String workAuth,
                                      Integer minYears, boolean hasCv, String skills, String savedBy) {}
}
