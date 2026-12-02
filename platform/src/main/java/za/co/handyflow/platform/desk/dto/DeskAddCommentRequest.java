package za.co.handyflow.platform.desk.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DeskAddCommentRequest(
        @NotBlank @Size(max = 10000) String body,
                  boolean internal,    // true = staff-only note, not visible to customer
                  @Size(max = 200) String authorName   // used by public (customer) endpoint only
) {}
