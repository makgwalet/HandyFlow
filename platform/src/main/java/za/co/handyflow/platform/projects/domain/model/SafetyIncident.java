package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/** A health and safety incident or near miss on a project. */
@Entity
@Table(name = "project_safety_incidents")
@Getter
@NoArgsConstructor
public class SafetyIncident {

    @Id UUID id;
    @jakarta.persistence.Version @Column(nullable = false) long version;
    @Column(name = "tenant_id", nullable = false) UUID tenantId;
    @Column(name = "project_id", nullable = false) UUID projectId;
    @Column(name = "incident_number", nullable = false) int incidentNumber;
    @Column(name = "incident_type", nullable = false) String incidentType;
    @Column(name = "occurred_on", nullable = false) LocalDate occurredOn;
    @Column(name = "occurred_time") LocalTime occurredTime;
    String location;
    @Column(nullable = false) String description;
    @Column(name = "injured_name") String injuredName;
    @Column(name = "injured_company") String injuredCompany;
    @Column(name = "immediate_action") String immediateAction;
    @Column(name = "days_lost", nullable = false) int daysLost;
    @Column(nullable = false) boolean reportable;
    @Column(name = "reported_on") LocalDate reportedOn;
    @Column(name = "report_reference") String reportReference;
    @Column(name = "root_cause") String rootCause;
    @Column(nullable = false) String status = "OPEN";
    @Column(name = "closed_at") Instant closedAt;
    @Column(name = "closed_by_name") String closedByName;
    @Column(name = "created_by") UUID createdBy;
    @Column(name = "created_by_name") String createdByName;
    @Column(name = "created_at", nullable = false) Instant createdAt;
    @Column(name = "updated_at", nullable = false) Instant updatedAt;

    public static SafetyIncident create(UUID tenantId, UUID projectId, int number, UUID by, String byName) {
        SafetyIncident i = new SafetyIncident();
        i.id = UUID.randomUUID(); i.tenantId = tenantId; i.projectId = projectId; i.incidentNumber = number;
        i.createdBy = by; i.createdByName = byName; i.createdAt = Instant.now(); i.updatedAt = i.createdAt;
        return i;
    }

    /** Sets the facts of the incident. Not allowed once closed. */
    public void record(String type, LocalDate on, LocalTime time, String location, String description, String injuredName, String injuredCompany,
                       String immediateAction, int daysLost, boolean reportable, LocalDate reportedOn, String reportReference, String rootCause) {
        if ("CLOSED".equals(status)) throw new IllegalStateException("A closed incident cannot be changed");
        this.incidentType = type; this.occurredOn = on; this.occurredTime = time; this.location = location; this.description = description;
        this.injuredName = injuredName; this.injuredCompany = injuredCompany; this.immediateAction = immediateAction; this.daysLost = daysLost;
        this.reportable = reportable; this.reportedOn = reportedOn; this.reportReference = reportReference; this.rootCause = rootCause;
        this.updatedAt = Instant.now();
    }

    public void investigate() {
        if (!"OPEN".equals(status)) throw new IllegalStateException("Only an open incident can move to investigating");
        this.status = "INVESTIGATING"; this.updatedAt = Instant.now();
    }

    public void close(String byName) {
        if ("CLOSED".equals(status)) throw new IllegalStateException("This incident is already closed");
        this.status = "CLOSED"; this.closedAt = Instant.now(); this.closedByName = byName; this.updatedAt = this.closedAt;
    }
}
