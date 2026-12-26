package za.co.handyflow.platform.billing.dto;

import za.co.handyflow.platform.shared.ModuleRecords;

import java.time.Instant;
import java.util.List;

/**
 * What removing a module touches.
 *
 * @param affectedRecords all records together, or null when they could not be counted. Never zero for "not known"
 * @param counts          by kind, empty when not known
 * @param people          how many people have a role with rights in the module
 * @param linked          the company's other modules that work with this one
 * @param accessUntil     when access ends after the removal
 */
public record CancelPreviewResponse(
        String moduleKey,
        String moduleName,
        Long affectedRecords,
        String message,
        Instant accessUntil,
        List<ModuleRecords.Count> counts,
        int people,
        List<Linked> linked
) {
    /** @param needsIt true when the other module cannot work without this one */
    public record Linked(String key, String name, boolean needsIt) {}
}
