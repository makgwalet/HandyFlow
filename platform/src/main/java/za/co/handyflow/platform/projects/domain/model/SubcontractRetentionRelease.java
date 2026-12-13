package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Part of the retention held on an order, paid out through a draft AP bill. */
@Entity
@Table(name = "project_subcontract_retention_releases")
@Getter
@NoArgsConstructor
public class SubcontractRetentionRelease {

    @Id UUID id;
    @Column(name = "tenant_id", nullable = false) UUID tenantId;
    @Column(name = "project_id", nullable = false) UUID projectId;
    @Column(name = "order_id", nullable = false) UUID orderId;
    @Column(name = "release_number", nullable = false) int releaseNumber;
    @Column(nullable = false) BigDecimal amount;
    @Column(name = "vat_amount") BigDecimal vatAmount;
    @Column(name = "release_date", nullable = false) LocalDate releaseDate;
    @Column(nullable = false) String reason;
    @Column(name = "bill_id") UUID billId;
    @Column(name = "bill_number") String billNumber;
    @Column(name = "created_by") UUID createdBy;
    @Column(name = "created_by_name") String createdByName;
    @Column(name = "created_at", nullable = false) Instant createdAt;

    public static SubcontractRetentionRelease create(UUID tenantId, UUID projectId, UUID orderId, int number, BigDecimal amount, BigDecimal vat,
                                                     LocalDate date, String reason, UUID by, String byName) {
        SubcontractRetentionRelease r = new SubcontractRetentionRelease();
        r.id = UUID.randomUUID(); r.tenantId = tenantId; r.projectId = projectId; r.orderId = orderId; r.releaseNumber = number;
        r.amount = amount; r.vatAmount = vat; r.releaseDate = date; r.reason = reason; r.createdBy = by; r.createdByName = byName;
        r.createdAt = Instant.now();
        return r;
    }

    public void linkBill(UUID billId, String billNumber) { this.billId = billId; this.billNumber = billNumber; }
}
