package za.co.handyflow.platform.property.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

/** What a tenant sees and does in the portal beyond the original lease, payment and inspection views (PR-7). */
public final class PortalAccountDtos {
    private PortalAccountDtos() {}

    /** readOnly is true once the lease has ended: the tenant can still read and download, not act (R-PRT-04). */
    public record LandlordInfo(String name, String phone, String email, boolean readOnly) {}

    public record PortalNotice(UUID id, String type, String number, LocalDate givenOn, LocalDate termEnd, LocalDate effectiveDate,
                               java.math.BigDecimal proposedRent, String details, LocalDateTime acknowledgedAt) {}

    public record ProfileRequest(@Size(max = 20) String phone, @Email @Size(max = 255) String email) {}

    public record MaintenanceCreate(@NotBlank @Size(max = 120) String title, @Size(max = 2000) String description,
                                    @Pattern(regexp = "PLUMBING|ELECTRICAL|SECURITY|APPLIANCE|STRUCTURE|OTHER") String category, Boolean urgent) {}

    public record MaintenanceRow(UUID id, UUID leaseId, String lessee, String unit, String title, String description, String category,
                                 boolean urgent, String status, String staffNote, LocalDateTime createdAt, LocalDateTime resolvedAt) {}

    public record MaintenanceUpdate(@Pattern(regexp = "OPEN|IN_PROGRESS|DONE|CANCELLED") String status, @Size(max = 1000) String staffNote) {}
}
