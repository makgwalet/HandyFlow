package za.co.handyflow.platform.tasks.dto;

import java.util.List;
import java.util.UUID;

/** How many tasks were changed, and for each one that was not, why. */
public record BulkTaskResponse(int changed, List<Failure> failed) {
    public record Failure(UUID taskId, String reason) {}
}
