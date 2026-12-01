package za.co.handyflow.platform.crm.dto;

import java.util.List;
import java.util.UUID;

/** How many were changed, and why each of the others was not. */
public record BulkCustomerResponse(int done, int failed, List<Failure> failures) {
    public record Failure(UUID id, String reason) {}
}
