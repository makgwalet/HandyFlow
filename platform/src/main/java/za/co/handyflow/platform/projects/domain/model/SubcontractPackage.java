package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A part of the work to be sublet, paid from one budget line. */
@Entity
@Table(name = "project_subcontract_packages")
@Getter
@NoArgsConstructor
public class SubcontractPackage {

    @Id UUID id;
    @jakarta.persistence.Version @Column(nullable = false) long version;
    @Column(name = "tenant_id",  nullable = false) UUID tenantId;
    @Column(name = "project_id", nullable = false) UUID projectId;
    @Column(name = "package_number", nullable = false) int packageNumber;
    @Column(nullable = false) String name;
    String scope;
    @Column(name = "budget_line_id") UUID budgetLineId;
    @Column(name = "budget_amount", nullable = false) BigDecimal budgetAmount = BigDecimal.ZERO;
    @Column(nullable = false) String status = "OPEN";
    @Column(name = "created_at", nullable = false) Instant createdAt;
    @Column(name = "updated_at", nullable = false) Instant updatedAt;

    public static SubcontractPackage create(UUID tenantId, UUID projectId, int number, String name, String scope, UUID budgetLineId, BigDecimal budget) {
        SubcontractPackage p = new SubcontractPackage();
        p.id = UUID.randomUUID();
        p.tenantId = tenantId; p.projectId = projectId; p.packageNumber = number;
        p.name = name; p.scope = scope; p.budgetLineId = budgetLineId; p.budgetAmount = budget;
        p.createdAt = Instant.now(); p.updatedAt = p.createdAt;
        return p;
    }

    public void change(String name, String scope, UUID budgetLineId, BigDecimal budget) {
        if ("CLOSED".equals(status)) throw new IllegalStateException("A closed package cannot be changed");
        this.name = name; this.scope = scope; this.budgetLineId = budgetLineId; this.budgetAmount = budget; this.updatedAt = Instant.now();
    }

    public void markAwarded() { if ("OPEN".equals(status)) { this.status = "AWARDED"; this.updatedAt = Instant.now(); } }
    public void close() { this.status = "CLOSED"; this.updatedAt = Instant.now(); }
}
