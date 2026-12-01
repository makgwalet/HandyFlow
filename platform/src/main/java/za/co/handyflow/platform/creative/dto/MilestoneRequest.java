package za.co.handyflow.platform.creative.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record MilestoneRequest(@NotBlank @Size(max = 255) String title, LocalDate dueDate) {}
