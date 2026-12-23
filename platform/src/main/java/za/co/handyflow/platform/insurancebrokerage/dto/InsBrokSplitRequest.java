package za.co.handyflow.platform.insurancebrokerage.dto;

import java.util.List;
import java.util.UUID;

/** The advisers a policy's commission is shared between. An empty or missing list means not split from the date. No date means today. */
public record InsBrokSplitRequest(List<Share> shares, java.time.LocalDate effectiveFrom) {
    public record Share(UUID adviserUserId, int percent) {}
}
