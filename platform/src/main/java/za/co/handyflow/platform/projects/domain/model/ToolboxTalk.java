package za.co.handyflow.platform.projects.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/** A toolbox talk held on site: topic, presenter and who attended. */
@Entity
@Table(name = "project_toolbox_talks")
@Getter
@NoArgsConstructor
public class ToolboxTalk {

    @Id UUID id;
    @Column(name = "tenant_id", nullable = false) UUID tenantId;
    @Column(name = "project_id", nullable = false) UUID projectId;
    @Column(name = "talk_date", nullable = false) LocalDate talkDate;
    @Column(nullable = false) String topic;
    String presenter;
    String attendees;
    @Column(name = "attendee_count", nullable = false) int attendeeCount;
    String notes;
    @Column(name = "created_by_name") String createdByName;
    @Column(name = "created_at", nullable = false) Instant createdAt;

    public static ToolboxTalk create(UUID tenantId, UUID projectId, LocalDate date, String topic, String presenter, String attendees, int count,
                                     String notes, String byName) {
        ToolboxTalk t = new ToolboxTalk();
        t.id = UUID.randomUUID(); t.tenantId = tenantId; t.projectId = projectId; t.talkDate = date; t.topic = topic; t.presenter = presenter;
        t.attendees = attendees; t.attendeeCount = count; t.notes = notes; t.createdByName = byName; t.createdAt = Instant.now();
        return t;
    }
}
