package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A permit to work (hot work, heights, confined space and so on) issued on a project for a set period. */
@Entity
@Table(name = "project_work_permits")
@Getter
@NoArgsConstructor
public class WorkPermit {

    @Id UUID id;
    @Column(name = "tenant_id", nullable = false) UUID tenantId;
    @Column(name = "project_id", nullable = false) UUID projectId;
    @Column(name = "permit_number", nullable = false) int permitNumber;
    @Column(name = "permit_type", nullable = false) String permitType;
    @Column(nullable = false) String description;
    String location;
    @Column(name = "holder_name", nullable = false) String holderName;
    @Column(name = "holder_company") String holderCompany;
    String precautions;
    @Column(name = "valid_from", nullable = false) LocalDate validFrom;
    @Column(name = "valid_until", nullable = false) LocalDate validUntil;
    @Column(nullable = false) String status;
    @Column(name = "issued_by_name") String issuedByName;
    @Column(name = "closed_on") LocalDate closedOn;
    @Column(name = "closed_by_name") String closedByName;
    @Column(name = "close_note") String closeNote;
    @Column(name = "created_at", nullable = false) Instant createdAt;

    public static WorkPermit issue(UUID tenantId, UUID projectId, int number, String type, String description, String location, String holder, String company,
                                   String precautions, LocalDate from, LocalDate until, String issuedBy) {
        WorkPermit p = new WorkPermit();
        p.id = UUID.randomUUID(); p.tenantId = tenantId; p.projectId = projectId; p.permitNumber = number; p.permitType = type; p.description = description;
        p.location = location; p.holderName = holder; p.holderCompany = company; p.precautions = precautions; p.validFrom = from; p.validUntil = until;
        p.status = "ISSUED"; p.issuedByName = issuedBy; p.createdAt = Instant.now();
        return p;
    }

    public void finish(boolean cancelled, LocalDate on, String by, String note) {
        this.status = cancelled ? "CANCELLED" : "CLOSED"; this.closedOn = on; this.closedByName = by; this.closeNote = note;
    }
}
