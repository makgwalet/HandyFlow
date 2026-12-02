package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record KbArticleRequest(@NotBlank @Size(max = 200) String title, @Size(max = 500) String summary,
                               @NotBlank @Size(max = 20000) String body, UUID categoryId, String audience) {}
