package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.List;
import java.util.UUID;

/** The advisers a policy's commission is shared between. An empty or missing list removes the split. */
public record InsBrokSplitRequest(List<Share> shares) {
    public record Share(UUID adviserUserId, int percent) {}
}
