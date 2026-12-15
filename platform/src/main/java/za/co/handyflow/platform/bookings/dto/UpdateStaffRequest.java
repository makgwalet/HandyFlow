package za.co.handyflow.platform.bookings.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.UUID;

public record UpdateStaffRequest(
        @NotBlank String name,
        String email,
        String phone,
        /** Link this person to a login. Null leaves the link as it is. */ UUID userId,
        /** True removes the link. */ boolean unlinkUser
) {}
