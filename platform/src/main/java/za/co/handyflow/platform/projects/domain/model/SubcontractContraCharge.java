package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

/** A deduction from what a claim pays (damage, attendance, late completion), ex VAT. */
@Entity
@Table(name = "project_subcontract_contra_charges")
@Getter
@NoArgsConstructor
public class SubcontractContraCharge {

    @Id UUID id;
    @Column(name = "tenant_id", nullable = false) UUID tenantId;
    @Column(name = "claim_id", nullable = false) UUID claimId;
    @Column(nullable = false) String description;
    @Column(nullable = false) BigDecimal amount;

    public static SubcontractContraCharge create(UUID tenantId, UUID claimId, String description, BigDecimal amount) {
        SubcontractContraCharge c = new SubcontractContraCharge();
        c.id = UUID.randomUUID(); c.tenantId = tenantId; c.claimId = claimId; c.description = description; c.amount = amount;
        return c;
    }
}
