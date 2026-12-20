package za.co.handyflow.platform.property.dto;
import jakarta.validation.constraints.NotBlank; import jakarta.validation.constraints.NotNull;
import java.time.Instant; import java.util.List; import java.util.Map; import java.util.UUID;
public record CreateInspectionRequest(
        UUID                       leaseId,
        @NotBlank @jakarta.validation.constraints.Pattern(regexp = "(?i)MOVE_IN|MOVE_OUT|ROUTINE|MAINTENANCE", message = "Type must be MOVE_IN, MOVE_OUT, ROUTINE or MAINTENANCE") String type,            // MOVE_IN, MOVE_OUT, ROUTINE, MAINTENANCE
        @NotNull  Instant          inspectedAt,
        @jakarta.validation.constraints.Size(max = 100) String inspectedBy,
        @jakarta.validation.constraints.Pattern(regexp = "(?i)EXCELLENT|GOOD|FAIR|POOR", message = "Condition must be EXCELLENT, GOOD, FAIR or POOR") String overallCondition,// EXCELLENT, GOOD, FAIR, POOR
        String                     notes,
        List<Map<String, String>>  items,           // [{room, condition, notes}, ...]
        List<String>               photoUrls
) {}