package za.co.handyflow.platform.creative.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;

/** A template's name and its tasks. {@code stage} is empty for a task under no stage; {@code dayOffset} is days after the start date. */
public record TemplateRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 50) String jobType,
        @Size(max = 2000) String description,
        @Valid List<Item> items
) {
    public record Item(@Size(max = 255) String stage, @NotBlank @Size(max = 255) String title, BigDecimal estimatedHours, Integer dayOffset) {}
}
