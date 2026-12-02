package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** {@code items} is empty in the list and filled when one template is opened. */
public record TemplateResponse(UUID id, String name, String jobType, String description, int taskCount, List<Item> items) {
    public record Item(String stage, String title, BigDecimal estimatedHours, Integer dayOffset) {}
}
