package za.co.handyflow.platform.identity.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Renames a role and sets its description. Permissions are changed separately. */
public record UpdateRoleRequest(@NotBlank @Size(max = 100) String name, @Size(max = 255) String description) {}
