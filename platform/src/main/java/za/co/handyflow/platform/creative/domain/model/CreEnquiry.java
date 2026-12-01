package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** A prospective piece of creative work, before it is a job. NEW until it is converted to a job or marked lost. */
@Entity
@Table(name = "cre_enquiries")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreEnquiry {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "customer_id")   private UUID   customerId;
    @Column(name = "contact_name",  nullable = false) private String contactName;
    @Column(name = "contact_email") private String contactEmail;
    @Column(name = "contact_phone") private String contactPhone;
    @Column(nullable = false)       private String subject;
    @Column(name = "job_type", nullable = false) private String jobType = "OTHER";
    private String message;
    private String source;
    @Column(nullable = false)       private String status = "NEW";
    @Column(name = "lost_reason")   private String lostReason;
    @Column(name = "job_id")        private UUID   jobId;
    @Column(name = "created_by")    private UUID   createdBy;
    @Column(name = "created_at")    private Instant createdAt;
    @Column(name = "updated_at")    private Instant updatedAt;
    @Column(name = "deleted_at")    private Instant deletedAt;

    @Version private Long version;

    public static CreEnquiry create(TenantId tenantId, UUID customerId, String contactName, String contactEmail, String contactPhone,
                                    String subject, String jobType, String message, String source, UUID createdBy) {
        CreEnquiry e = new CreEnquiry();
        e.tenantId     = tenantId;
        e.customerId   = customerId;
        e.contactName  = contactName;
        e.contactEmail = contactEmail;
        e.contactPhone = contactPhone;
        e.subject      = subject;
        e.jobType      = jobType != null ? jobType : "OTHER";
        e.message      = message;
        e.source       = source;
        e.createdBy    = createdBy;
        e.createdAt    = Instant.now();
        e.updatedAt    = e.createdAt;
        return e;
    }

    public void updateDetails(UUID customerId, String contactName, String contactEmail, String contactPhone,
                              String subject, String jobType, String message, String source) {
        this.customerId   = customerId;
        this.contactName  = contactName;
        this.contactEmail = contactEmail;
        this.contactPhone = contactPhone;
        this.subject      = subject;
        if (jobType != null) this.jobType = jobType;
        this.message      = message;
        this.source       = source;
        touch();
    }

    public void markConverted(UUID jobId) { this.status = "CONVERTED"; this.jobId = jobId; this.lostReason = null; touch(); }
    public void markLost(String reason)   { this.status = "LOST"; this.lostReason = reason; touch(); }
    public void reopen()                  { this.status = "NEW"; this.lostReason = null; touch(); }

    private void touch() { this.updatedAt = Instant.now(); }
}
