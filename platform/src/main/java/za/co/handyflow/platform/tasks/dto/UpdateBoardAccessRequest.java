package za.co.handyflow.platform.tasks.dto;

import jakarta.validation.constraints.NotBlank;

import java.util.List;
import java.util.UUID;

public record UpdateBoardAccessRequest(@NotBlank String visibility, List<UUID> memberIds) {}
