package za.co.handyflow.platform.desk.dto;

import java.time.Instant;
import java.util.UUID;

public record KbArticleDto(UUID id, String title, String summary, String body, UUID categoryId, String status, String audience,
                           String authorName, int helpfulYes, int helpfulNo, int viewCount, Instant publishedAt, Instant updatedAt) {}
