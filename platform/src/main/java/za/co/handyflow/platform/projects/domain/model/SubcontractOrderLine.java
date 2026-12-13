package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.UUID;

@Entity
@Table(name = "project_subcontract_order_lines")
@Getter
@NoArgsConstructor
public class SubcontractOrderLine {

    @Id UUID id;
    @Column(name = "tenant_id", nullable = false) UUID tenantId;
    @Column(name = "order_id",  nullable = false) UUID orderId;
    @Column(name = "line_number", nullable = false) int lineNumber;
    @Column(nullable = false) String description;
    @Column(nullable = false) BigDecimal amount;

    public static SubcontractOrderLine create(UUID tenantId, UUID orderId, int number, String description, BigDecimal amount) {
        SubcontractOrderLine l = new SubcontractOrderLine();
        l.id = UUID.randomUUID(); l.tenantId = tenantId; l.orderId = orderId; l.lineNumber = number;
        l.description = description; l.amount = amount;
        return l;
    }
}
