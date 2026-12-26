package za.co.handyflow.platform.agriculture.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.agriculture.domain.rules.AgJobCardRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgJobCardRules.Action;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A piece of work on a farm given to a worker: what to do, where, by when, a checklist, the hours worked and photos, and a
 * supervisor's approval. An approved or cancelled card never changes again. The state moves only through the methods here, which ask
 * {@link AgJobCardRules} first. See docs/agriculture/AGRICULTURE-JOB-CARDS-2026-12-26.md.
 */
@Entity
@Table(name = "ag_job_cards")
@EntityListeners(AgAuditListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgJobCard implements AgAudited {

    @Embedded
    private AgAuditStamp audit = new AgAuditStamp();

    @Override public AgAuditStamp getAudit() { return audit; }
    @Override public void setAudit(AgAuditStamp audit) { this.audit = audit; }

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "farm_id", nullable = false)
    private UUID farmId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(columnDefinition = "TEXT")
    private String instructions;

    @Column(name = "task_type", nullable = false)
    private String taskType = "GENERAL";

    @Column(nullable = false)
    private String priority = "NORMAL";

    @Column(nullable = false)
    private String status = AgJobCardRules.OPEN;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(name = "production_area_id")
    private UUID productionAreaId;

    @Column(name = "group_id")
    private UUID groupId;

    @Column(name = "crop_cycle_id")
    private UUID cropCycleId;

    @Column(name = "assigned_to")
    private UUID assignedTo;

    @Column(name = "assigned_to_name")
    private String assignedToName;

    @Column(name = "assigned_at")
    private Instant assignedAt;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "submitted_at")
    private Instant submittedAt;

    @Column(name = "completion_note", columnDefinition = "TEXT")
    private String completionNote;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_by_name")
    private String approvedByName;

    @Column(name = "returned_at")
    private Instant returnedAt;

    @Column(name = "return_reason", columnDefinition = "TEXT")
    private String returnReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancel_reason", columnDefinition = "TEXT")
    private String cancelReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public static AgJobCard create(TenantId tenantId, UUID farmId, String title, String instructions, String taskType, String priority,
                                   LocalDate dueDate, UUID productionAreaId, UUID groupId, UUID cropCycleId) {
        if (tenantId == null) throw new IllegalArgumentException("tenantId is required");
        if (farmId == null) throw new IllegalArgumentException("farmId is required");
        AgJobCard c = new AgJobCard();
        c.tenantId = tenantId;
        c.farmId = farmId;
        c.title = AgJobCardRules.title(title);
        c.instructions = AgJobCardRules.instructions(instructions);
        c.taskType = AgJobCardRules.taskType(taskType);
        c.priority = AgJobCardRules.priority(priority);
        c.dueDate = dueDate;
        c.productionAreaId = productionAreaId;
        c.groupId = groupId;
        c.cropCycleId = cropCycleId;
        c.createdAt = Instant.now();
        c.updatedAt = c.createdAt;
        return c;
    }

    /** Changes what the card says. The farm never changes; the links must already have been checked against it. */
    public void edit(String title, String instructions, String taskType, String priority, LocalDate dueDate,
                     UUID productionAreaId, UUID groupId, UUID cropCycleId) {
        AgJobCardRules.require(status, Action.EDIT);
        this.title = AgJobCardRules.title(title);
        this.instructions = AgJobCardRules.instructions(instructions);
        this.taskType = AgJobCardRules.taskType(taskType);
        this.priority = AgJobCardRules.priority(priority);
        this.dueDate = dueDate;
        this.productionAreaId = productionAreaId;
        this.groupId = groupId;
        this.cropCycleId = cropCycleId;
    }

    /** Gives the card to a person (or to someone else). Work already started stays started. */
    public void assign(UUID userId, String name) {
        AgJobCardRules.require(status, Action.ASSIGN);
        if (userId == null) throw new IllegalArgumentException("Pick the person to give the card to");
        boolean someoneElse = !userId.equals(assignedTo);
        this.assignedTo = userId;
        this.assignedToName = name;
        this.assignedAt = Instant.now();
        if (AgJobCardRules.OPEN.equals(status)) this.status = AgJobCardRules.after(Action.ASSIGN);
        else if (someoneElse) { this.status = AgJobCardRules.ASSIGNED; this.startedAt = null; }
    }

    public void start() {
        AgJobCardRules.require(status, Action.START);
        this.status = AgJobCardRules.after(Action.START);
        this.startedAt = Instant.now();
    }

    public void submit(String note) {
        AgJobCardRules.require(status, Action.SUBMIT);
        this.completionNote = AgJobCardRules.note(note, false, "a note");
        this.status = AgJobCardRules.after(Action.SUBMIT);
        if (startedAt == null) startedAt = Instant.now();
        this.submittedAt = Instant.now();
    }

    public void approve(UUID by, String byName) {
        AgJobCardRules.require(status, Action.APPROVE);
        this.status = AgJobCardRules.after(Action.APPROVE);
        this.approvedAt = Instant.now();
        this.approvedBy = by;
        this.approvedByName = byName;
    }

    public void sendBack(String reason) {
        AgJobCardRules.require(status, Action.SEND_BACK);
        this.returnReason = AgJobCardRules.note(reason, true, "a reason for sending the card back");
        this.returnedAt = Instant.now();
        this.status = AgJobCardRules.after(Action.SEND_BACK);
        this.submittedAt = null;
    }

    public void cancel(String reason) {
        AgJobCardRules.require(status, Action.CANCEL);
        this.cancelReason = AgJobCardRules.note(reason, true, "a reason for cancelling the card");
        this.cancelledAt = Instant.now();
        this.status = AgJobCardRules.after(Action.CANCEL);
    }

    @PreUpdate
    void onUpdate() { this.updatedAt = Instant.now(); }
}
