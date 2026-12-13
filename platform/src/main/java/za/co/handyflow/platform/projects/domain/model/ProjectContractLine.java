package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One line of a project's schedule of values: what the client agreed to pay for a part of the work. */
@Entity
@Table(name = "project_contract_lines")
@Getter
@NoArgsConstructor
public class ProjectContractLine {

    @Id UUID id;
    @jakarta.persistence.Version @Column(nullable = false) long version;
    @Column(name = "tenant_id",  nullable = false) UUID tenantId;
    @Column(name = "project_id", nullable = false) UUID projectId;
    @Column(name = "line_number", nullable = false) int lineNumber;
    @Column(nullable = false) String description;
    @Column(nullable = false) BigDecimal amount;
    /** Set when the line is an approved change order's price. */
    @Column(name = "change_order_id") UUID changeOrderId;
    @Column(name = "created_at", nullable = false) Instant createdAt;
    @Column(name = "updated_at", nullable = false) Instant updatedAt;

    public static ProjectContractLine create(UUID tenantId, UUID projectId, int lineNumber, String description, BigDecimal amount, UUID changeOrderId) {
        ProjectContractLine l = new ProjectContractLine();
        l.id = UUID.randomUUID();
        l.tenantId = tenantId; l.projectId = projectId; l.lineNumber = lineNumber;
        l.description = description; l.amount = amount; l.changeOrderId = changeOrderId;
        l.createdAt = Instant.now(); l.updatedAt = l.createdAt;
        return l;
    }

    public void change(String description, BigDecimal amount) {
        this.description = description; this.amount = amount; this.updatedAt = Instant.now();
    }
}
