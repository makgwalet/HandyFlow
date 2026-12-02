package za.co.handyflow.platform.identity.dto.request;

import jakarta.validation.constraints.Size;

/** Copies a role with its permissions. Name empty means "<NAME> COPY". Nobody is given the copy. */
public record CloneRoleRequest(@Size(max = 100) String name, @Size(max = 255) String description) {}
