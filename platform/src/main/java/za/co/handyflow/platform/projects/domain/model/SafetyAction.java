package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A corrective action that comes out of an incident. */
@Entity
@Table(name = "project_safety_actions")
@Getter
@NoArgsConstructor
public class SafetyAction {

    @Id UUID id;
    @Column(name = "tenant_id", nullable = false) UUID tenantId;
    @Column(name = "incident_id", nullable = false) UUID incidentId;
    @Column(nullable = false) String description;
    @Column(name = "assigned_to_name") String assignedToName;
    @Column(name = "due_date") LocalDate dueDate;
    @Column(name = "done_on") LocalDate doneOn;
    @Column(name = "created_at", nullable = false) Instant createdAt;

    public static SafetyAction create(UUID tenantId, UUID incidentId, String description, String assignedToName, LocalDate dueDate) {
        SafetyAction a = new SafetyAction();
        a.id = UUID.randomUUID(); a.tenantId = tenantId; a.incidentId = incidentId; a.description = description;
        a.assignedToName = assignedToName; a.dueDate = dueDate; a.createdAt = Instant.now();
        return a;
    }

    public void markDone(LocalDate on) { this.doneOn = on; }
    public void reopen() { this.doneOn = null; }
}
