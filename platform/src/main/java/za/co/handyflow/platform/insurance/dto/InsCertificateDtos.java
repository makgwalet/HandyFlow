package za.co.handyflow.platform.insurance.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** The register of insurance certificates held for contractors and suppliers. */
public final class InsCertificateDtos {
    private InsCertificateDtos() {}

    public record CertificateRequest(@NotBlank @Size(max = 200) String contractorName, @Size(max = 200) String contact, @NotBlank String certType,
                                     @Size(max = 200) String insurerName, @Size(max = 100) String policyNumber, BigDecimal coverAmount,
                                     LocalDate validFrom, LocalDate expiryDate, @Size(max = 1000) String notes,
                                     @Size(max = 10) String linkType, @Size(max = 200) String linkLabel) {}

    public record CertificateResponse(UUID id, String contractorName, String contact, String certType, String insurerName, String policyNumber, BigDecimal coverAmount,
                                      LocalDate validFrom, LocalDate expiryDate, String notes, String linkType, String linkLabel, String state, Long daysLeft,
                                      boolean hasFile, String fileName, Long sizeBytes, Instant updatedAt) {}

    public record Totals(long valid, long expiring, long expired, long noFile) {}
}
