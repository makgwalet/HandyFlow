package za.co.handyflow.platform.recruitmentagency.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.UUID;

/** A person at a client the agency deals with. One is the main contact; one or more can receive invoices. */
@Entity
@Table(name = "reca_client_contacts")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RecAgencyClientContact {

    @Id
    private UUID id = UUID.randomUUID();

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "client_id", nullable = false)
    private UUID clientId;

    @Column(name = "full_name", nullable = false)
    private String fullName;

    @Column(name = "job_title")
    private String jobTitle;

    @Column(name = "email")
    private String email;

    @Column(name = "phone")
    private String phone;

    @Column(name = "role", nullable = false)
    private String role = "OTHER"; // HIRING_MANAGER | HR | FINANCE | DECISION_MAKER | OTHER

    @Column(name = "is_primary", nullable = false)
    private boolean mainContact;

    @Column(name = "receives_invoices", nullable = false)
    private boolean receivesInvoices;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "deleted_at")
    private Instant deletedAt;

    public static RecAgencyClientContact create(UUID tenantId, UUID clientId, String fullName, String jobTitle,
                                                String email, String phone, String role, boolean primary,
                                                boolean receivesInvoices) {
        RecAgencyClientContact c = new RecAgencyClientContact();
        c.tenantId = tenantId;
        c.clientId = clientId;
        c.createdAt = Instant.now();
        c.apply(fullName, jobTitle, email, phone, role, primary, receivesInvoices);
        return c;
    }

    public void apply(String fullName, String jobTitle, String email, String phone, String role,
                      boolean primary, boolean receivesInvoices) {
        this.fullName = fullName.trim();
        this.jobTitle = blank(jobTitle);
        this.email = blank(email);
        this.phone = blank(phone);
        this.role = role == null || role.isBlank() ? "OTHER" : role;
        this.mainContact = primary;
        this.receivesInvoices = receivesInvoices;
        this.updatedAt = Instant.now();
    }

    public void demoteFromPrimary() {
        this.mainContact = false;
        this.updatedAt = Instant.now();
    }

    public void remove() {
        this.deletedAt = Instant.now();
        this.mainContact = false;
        this.updatedAt = Instant.now();
    }

    private static String blank(String v) {
        return v == null || v.isBlank() ? null : v.trim();
    }
}
