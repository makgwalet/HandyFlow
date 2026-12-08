package za.co.handyflow.platform.earthmoving.dto;
import jakarta.validation.constraints.NotBlank;
public record UpdateAssetStatusRequest(
        @NotBlank String status,
        String note,
        String overrideReason,
        /** For a machine leaving a hire: the day it really came off hire, when that is not today. At most 14 days back. */
        java.time.LocalDate effectiveDate
) {
    public UpdateAssetStatusRequest(String status, String note, String overrideReason) { this(status, note, overrideReason, null); }
    public UpdateAssetStatusRequest(String status, String note) { this(status, note, null, null); }
}