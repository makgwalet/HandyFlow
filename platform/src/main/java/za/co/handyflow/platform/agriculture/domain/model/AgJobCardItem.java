package za.co.handyflow.platform.agriculture.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.agriculture.domain.rules.AgJobCardRules;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** One step on a job card's checklist. A step can be ticked and un-ticked while the card is being worked; it is never edited or removed. */
@Entity
@Table(name = "ag_job_card_items")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgJobCardItem {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "job_card_id", nullable = false)
    private UUID jobCardId;

    @Column(nullable = false)
    private int position;

    @Column(nullable = false, length = 300)
    private String text;

    @Column(nullable = false)
    private boolean done;

    @Column(name = "done_at")
    private Instant doneAt;

    @Column(name = "done_by")
    private UUID doneBy;

    @Column(name = "done_by_name")
    private String doneByName;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static AgJobCardItem create(TenantId tenantId, UUID jobCardId, int position, String text) {
        if (tenantId == null) throw new IllegalArgumentException("tenantId is required");
        if (jobCardId == null) throw new IllegalArgumentException("jobCardId is required");
        AgJobCardItem i = new AgJobCardItem();
        i.tenantId = tenantId;
        i.jobCardId = jobCardId;
        i.position = position;
        i.text = AgJobCardRules.itemText(text);
        i.createdAt = Instant.now();
        return i;
    }

    public void setDone(boolean done, UUID by, String byName) {
        this.done = done;
        this.doneAt = done ? Instant.now() : null;
        this.doneBy = done ? by : null;
        this.doneByName = done ? byName : null;
    }
}
