package za.co.handyflow.platform.desk.dto;

import java.time.Instant;
import java.util.UUID;

/** One line in a staff list or a suggestion strip. */
public record KbListItem(UUID id, String title, String snippet, String status, String audience, int helpfulYes, int helpfulNo, Instant updatedAt) {}
