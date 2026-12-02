package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotNull;

public record KbFeedbackRequest(@NotNull Boolean helpful) {}
