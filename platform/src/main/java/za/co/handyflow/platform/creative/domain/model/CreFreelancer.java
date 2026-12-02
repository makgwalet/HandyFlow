package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** An external person working on one job at an agreed hourly or daily rate. Not a HandyFlow user. {@code exchangeRate} converts the currency to rand; empty for rand. */
@Entity
@Table(name = "cre_freelancers")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreFreelancer {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false, updatable = false))
    private TenantId tenantId;

    @Column(name = "job_id", nullable = false, updatable = false) private UUID jobId;
    @Column(nullable = false) private String name;
    private String skill;
    @Column(name = "rate_type", nullable = false) private String rateType;
    @Column(nullable = false, precision = 12, scale = 2) private BigDecimal rate;
    /** The column is CHAR(3) (migration V1041), so Hibernate's schema validation must be told it is a fixed-length character column, not VARCHAR. */
    @JdbcTypeCode(SqlTypes.CHAR) @Column(nullable = false, length = 3) private String currency;
    @Column(name = "exchange_rate", precision = 14, scale = 6) private BigDecimal exchangeRate;
    private String notes;
    @Column(name = "created_by", updatable = false) private UUID createdBy;
    @Column(name = "created_at", updatable = false) private Instant createdAt;
    @Column(name = "updated_at") private Instant updatedAt;

    @Version private Long version;

    public static CreFreelancer create(TenantId tenantId, UUID jobId, String name, String skill, String rateType, BigDecimal rate, String currency,
                                       BigDecimal exchangeRate, String notes, UUID createdBy) {
        CreFreelancer f = new CreFreelancer();
        f.tenantId = tenantId;
        f.jobId = jobId;
        f.createdBy = createdBy;
        f.createdAt = Instant.now();
        f.update(name, skill, rateType, rate, currency, exchangeRate, notes);
        return f;
    }

    /** Entries already approved keep the rate they were approved at; this changes entries not yet approved and those added later. */
    public void update(String name, String skill, String rateType, BigDecimal rate, String currency, BigDecimal exchangeRate, String notes) {
        this.name = name;
        this.skill = skill;
        this.rateType = rateType;
        this.rate = rate;
        this.currency = currency;
        this.exchangeRate = exchangeRate;
        this.notes = notes;
        this.updatedAt = Instant.now();
    }
}
