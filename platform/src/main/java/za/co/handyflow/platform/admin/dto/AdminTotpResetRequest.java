package za.co.handyflow.platform.admin.dto;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
public record AdminTotpResetRequest(@NotBlank @Size(min = 10, max = 500) String reason) {}
