package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Map;

public record CatalogueRequestBody(
        @NotBlank @Size(max = 200) String requesterName,
        @Size(max = 254) String requesterEmail,
        @Size(max = 50) String requesterPhone,
        Map<String, String> answers) {}
