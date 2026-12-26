package za.co.handyflow.platform.agriculture.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.agriculture.domain.rules.AgBudgetRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgBudgetRules.Action;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * A budget for one season of one farm. Its lines (money per enterprise and category) are separate rows. The state moves only through the
 * methods here, which ask {@link AgBudgetRules} first: a draft can be approved by a different person; an approved budget is locked and is
 * replaced by revising it. See docs/agriculture/AGRICULTURE-BUDGETS-2026-12-26.md.
 */
@Entity
@Table(name = "ag_budgets")
@EntityListeners(AgAuditListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgBudget implements AgAudited {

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

    /** SEASON or PERIOD. */
    @Column(nullable = false)
    private String kind = AgBudgetRules.SEASON_KIND;

    /** Set for a SEASON budget, null for a PERIOD budget. */
    @Column(name = "season_id")
    private UUID seasonId;

    @Column(name = "period_start")
    private LocalDate periodStart;

    @Column(name = "period_end")
    private LocalDate periodEnd;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(nullable = false)
    private int revision = 1;

    @Column(nullable = false)
    private String status = AgBudgetRules.DRAFT;

    @Column(length = 1000)
    private String notes;

    /** Whoever last wrote the lines. The approver must be someone else. */
    @Column(name = "prepared_by")
    private UUID preparedBy;

    @Column(name = "prepared_by_name")
    private String preparedByName;

    @Column(name = "approved_by")
    private UUID approvedBy;

    @Column(name = "approved_by_name")
    private String approvedByName;

    @Column(name = "approved_at")
    private Instant approvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    public static AgBudget create(TenantId tenantId, UUID farmId, UUID seasonId, String name, String notes, int revision, UUID by, String byName) {
        if (seasonId == null) throw new IllegalArgumentException("farm and season are required");
        return build(tenantId, farmId, seasonId, null, null, name, notes, revision, by, byName);
    }

    /** A budget for a date range, for the farm's livestock. */
    public static AgBudget createPeriod(TenantId tenantId, UUID farmId, LocalDate start, LocalDate end, String name, String notes, int revision, UUID by, String byName) {
        AgBudgetRules.kindOf(null, start, end);
        return build(tenantId, farmId, null, start, end, name, notes, revision, by, byName);
    }

    private static AgBudget build(TenantId tenantId, UUID farmId, UUID seasonId, LocalDate start, LocalDate end, String name, String notes,
                                  int revision, UUID by, String byName) {
        if (tenantId == null) throw new IllegalArgumentException("tenantId is required");
        if (farmId == null) throw new IllegalArgumentException("farm and season are required");
        AgBudget b = new AgBudget();
        b.tenantId = tenantId;
        b.farmId = farmId;
        b.kind = AgBudgetRules.kindOf(seasonId, start, end);
        b.seasonId = seasonId;
        b.periodStart = start;
        b.periodEnd = end;
        b.name = AgBudgetRules.name(name);
        b.notes = AgBudgetRules.notes(notes);
        b.revision = revision;
        b.preparedBy = by;
        b.preparedByName = byName;
        b.createdAt = Instant.now();
        b.updatedAt = b.createdAt;
        return b;
    }

    public boolean isPeriod() { return AgBudgetRules.PERIOD_KIND.equals(kind); }

    /** Called when the lines of this draft are written: it records who wrote them, and may change the name and notes. */
    public void linesWritten(String name, String notes, UUID by, String byName) {
        AgBudgetRules.require(status, Action.EDIT_LINES);
        this.name = AgBudgetRules.name(name);
        this.notes = AgBudgetRules.notes(notes);
        this.preparedBy = by;
        this.preparedByName = byName;
        this.updatedAt = Instant.now();
    }

    public void approve(UUID by, String byName) {
        AgBudgetRules.require(status, Action.APPROVE);
        this.status = AgBudgetRules.APPROVED;
        this.approvedBy = by;
        this.approvedByName = byName;
        this.approvedAt = Instant.now();
        this.updatedAt = approvedAt;
    }

    /** An older approved budget that a newer one has replaced. It keeps its lines exactly as they were. */
    public void supersede() {
        AgBudgetRules.require(status, Action.REVISE);
        this.status = AgBudgetRules.SUPERSEDED;
        this.updatedAt = Instant.now();
    }

    /** Asks whether this budget may be deleted (a draft only). */
    public void requireDeletable() { AgBudgetRules.require(status, Action.DELETE); }

    /** Asks whether this budget may be revised (an approved one only). */
    public void requireRevisable() { AgBudgetRules.require(status, Action.REVISE); }
}
