package za.co.handyflow.platform.agriculture.dto;

import java.util.List;
import java.util.UUID;

/** Which farms a user may use. {@code restricted} false means every farm (and the list is empty). */
public record FarmAccessResponse(UUID userId, boolean restricted, List<UUID> farmIds) {}
