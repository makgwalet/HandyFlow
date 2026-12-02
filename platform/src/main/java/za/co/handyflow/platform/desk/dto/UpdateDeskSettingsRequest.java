package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotBlank;

/** Only the profile is required; the other fields are left as they are when omitted. */
public record UpdateDeskSettingsRequest(@NotBlank String operatingProfile,
                                        String ticketPrefix,
                                        Integer reopenWindowDays,
                                        String reopenSlaPolicy) {
    public UpdateDeskSettingsRequest(String operatingProfile) {
        this(operatingProfile, null, null, null);
    }
}
