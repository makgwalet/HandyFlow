package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** Proof that a person was inducted on site, and until when it counts. No ID numbers are kept. */
@Entity
@Table(name = "project_site_inductions")
@Getter
@NoArgsConstructor
public class SiteInduction {

    @Id UUID id;
    @Column(name = "tenant_id", nullable = false) UUID tenantId;
    @Column(name = "project_id", nullable = false) UUID projectId;
    @Column(name = "person_name", nullable = false) String personName;
    String company;
    @Column(name = "inducted_on", nullable = false) LocalDate inductedOn;
    @Column(name = "valid_until") LocalDate validUntil;
    String topics;
    @Column(name = "inducted_by") String inductedBy;
    @Column(name = "created_at", nullable = false) Instant createdAt;

    public static SiteInduction create(UUID tenantId, UUID projectId, String person, String company, LocalDate on, LocalDate until, String topics, String by) {
        SiteInduction s = new SiteInduction();
        s.id = UUID.randomUUID(); s.tenantId = tenantId; s.projectId = projectId; s.personName = person; s.company = company; s.inductedOn = on;
        s.validUntil = until; s.topics = topics; s.inductedBy = by; s.createdAt = Instant.now();
        return s;
    }
}
