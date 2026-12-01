package za.co.handyflow.platform.creative.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** What to quote for a job: priced lines (from the service catalogue or typed in), and the scope the quote promises. */
public record CreateJobQuoteRequest(
        @NotEmpty @Size(max = 100) @Valid List<Line> lines,
        @Size(max = 4000) String inclusions,
        @Size(max = 4000) String exclusions,
        @Min(0) @Max(100) Integer includedRevisions,
        @Size(max = 4000) String notes
) {
    public record Line(
            UUID catalogueItemId,
            @NotBlank @Size(max = 500) String description,
            @Size(max = 50) String unit,
            @NotNull @DecimalMin("0.01") BigDecimal quantity,
            @NotNull @DecimalMin("0.00") BigDecimal unitPrice
    ) {}
}
