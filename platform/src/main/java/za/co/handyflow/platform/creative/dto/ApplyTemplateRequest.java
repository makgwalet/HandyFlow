package za.co.handyflow.platform.creative.dto;

import java.time.LocalDate;
import java.util.UUID;

/** The job to add the template's plan to, and the day the work starts (today when empty). */
public record ApplyTemplateRequest(@jakarta.validation.constraints.NotNull UUID jobId, LocalDate startDate) {}
