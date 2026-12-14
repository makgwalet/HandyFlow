package za.co.handyflow.platform.bookingagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/**
 * The practice shell — one row per tenant running this module, holding
 * the agency's own identity for branding client communications.
 * Directly mirrors PayBureauProfile/RecAgencyProfile's role.
 */
@Entity
@Table(name = "booka_agency_profiles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookAgencyProfile {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false, unique = true)
    private UUID tenantId;

    @Column(name = "agency_name", nullable = false)
    private String agencyName;

    @Column(name = "registration_number")
    private String registrationNumber;

    private String email;
    private String phone;

    @Column(name = "physical_address", columnDefinition = "TEXT")
    private String physicalAddress;

    @Column(name = "logo_url")
    private String logoUrl;

    @Column(name = "vat_number")
    private String vatNumber;

    @Column(name = "bank_name")
    private String bankName;

    @Column(name = "bank_account_holder")
    private String bankAccountHolder;

    @Column(name = "bank_account_number")
    private String bankAccountNumber;

    @Column(name = "bank_branch_code")
    private String bankBranchCode;

    @Column(name = "invoice_terms", columnDefinition = "TEXT")
    private String invoiceTerms;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static BookAgencyProfile create(UUID tenantId, String agencyName) {
        BookAgencyProfile p = new BookAgencyProfile();
        p.tenantId = tenantId;
        p.agencyName = agencyName;
        p.createdAt = Instant.now();
        p.updatedAt = Instant.now();
        return p;
    }

    public void update(String agencyName, String registrationNumber, String email,
                       String phone, String physicalAddress, String logoUrl) {
        this.agencyName = agencyName;
        this.registrationNumber = registrationNumber;
        this.email = email;
        this.phone = phone;
        this.physicalAddress = physicalAddress;
        this.logoUrl = logoUrl;
        this.updatedAt = Instant.now();
    }

    /** What a tax invoice needs besides the agency's name: VAT number, where to pay, and the terms. Blank becomes empty. */
    public void updateBilling(String vatNumber, String bankName, String bankAccountHolder, String bankAccountNumber,
                              String bankBranchCode, String invoiceTerms) {
        this.vatNumber = blankToNull(vatNumber);
        this.bankName = blankToNull(bankName);
        this.bankAccountHolder = blankToNull(bankAccountHolder);
        this.bankAccountNumber = blankToNull(bankAccountNumber);
        this.bankBranchCode = blankToNull(bankBranchCode);
        this.invoiceTerms = blankToNull(invoiceTerms);
        this.updatedAt = Instant.now();
    }

    private static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
