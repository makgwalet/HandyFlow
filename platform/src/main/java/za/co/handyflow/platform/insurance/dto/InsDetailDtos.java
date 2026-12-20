package za.co.handyflow.platform.insurance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response shapes for a policy's items, contacts, documents and the cover overview. */
public final class InsDetailDtos {
    private InsDetailDtos() {}

    /** {@code assetSource} + {@code assetId} link the item to a real asset (Fleet vehicle, Earthmoving machine, Property building); both or neither. */
    public record ItemRequest(@NotBlank @Size(max = 300) String description, String assetType, @Size(max = 500) String assetReference,
                              BigDecimal sumInsured, @Size(max = 1000) String notes, String assetSource, UUID assetId) {}
    public record ItemResponse(UUID id, String description, String assetType, String assetReference, BigDecimal sumInsured, String notes,
                               String assetSource, UUID assetId, String assetName) {}

    public record ContactRequest(@NotBlank String role, @NotBlank @Size(max = 200) String name, @Size(max = 50) String phone, @Size(max = 200) String email) {}
    public record ContactResponse(UUID id, String role, String name, String phone, String email) {}

    public record DocumentResponse(UUID id, String docType, String fileName, String contentType, long sizeBytes, String uploadedName, Instant uploadedAt) {}

    public record LineSummary(String lineOfBusiness, long policies, BigDecimal sumInsured, BigDecimal yearlyPremium) {}
    public record EndingSoon(UUID id, String policyNumber, String insurerName, String lineOfBusiness, String assetReference, LocalDate expiryDate, long daysLeft) {}
    public record Overview(BigDecimal totalSumInsured, BigDecimal yearlyPremium, long inForce, long startingLater, long endingSoon,
                           long endedWithoutRenewal, List<LineSummary> byLine, List<EndingSoon> soon,
                           long assetsChecked, long assetsWithoutCover) {}

    // ── cover gap ──
    public record GapRow(String source, String sourceName, UUID assetId, String name, String reference, String assetType, LocalDate acquiredOn,
                         String state, LocalDate coveredUntil, UUID policyId, String policyNumber, boolean excluded, String excludeReason) {}
    public record CoverGap(long total, long covered, long lapsed, long startsLater, long uncovered, long excluded, List<String> sourcesChecked, List<GapRow> rows) {}
    public record ExcludeRequest(@NotBlank String source, @jakarta.validation.constraints.NotNull UUID assetId, @NotBlank @Size(max = 300) String reason) {}
    public record AssetHit(String source, String sourceName, UUID assetId, String name, String reference, String assetType, String state, LocalDate coveredUntil) {}
    public record AssetCover(String state, LocalDate coveredUntil, UUID policyId, String policyNumber, String insurerName) {}
}
