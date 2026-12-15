package za.co.handyflow.platform.bookings.dto;

import jakarta.validation.constraints.NotBlank;
import java.util.UUID;

public record CreateStaffRequest(
        @NotBlank @jakarta.validation.constraints.Size(max = 200) String name,
        @jakarta.validation.constraints.Email @jakarta.validation.constraints.Size(max = 200) String email,
        @jakarta.validation.constraints.Size(max = 30) String phone,
        UUID employeeId,
        UUID userId
) {}