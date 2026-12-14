package za.co.handyflow.platform.projects;

import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * What other modules (Accounts payable, Expenses, Procurement ...) may ask of Projects to put a cost on a project. Plain values only.
 * Every posting needs a unique key built from the source document and event, so a retry or a second call never posts twice.
 */
public interface ProjectCosting {

    record LineChoice(UUID id, String label) {}

    record Target(UUID projectId, String projectNumber, String projectName, List<LineChoice> lines) {}

    /**
     * Refuses unless the signed-in person may see the project, the project accepts cost (not closed) and the budget line belongs to it.
     * A cost needs both a project and a budget line.
     */
    void requireCostAllowed(TenantId tenantId, UUID projectId, UUID budgetLineId);

    /** Adds incurred cost, ex VAT, to a budget line. A negative amount takes cost off (a cancelled bill, a credit). */
    void postActual(TenantId tenantId, UUID projectId, UUID budgetLineId, BigDecimal amountExVat, String sourceType, String sourceRef,
                    String description, LocalDate date, String idempotencyKey, UUID actorId, String actorName);

    /** Adds a commitment (money promised, not yet spent) to a budget line. A negative amount releases one. Same key rule as postActual. */
    void commit(TenantId tenantId, UUID projectId, UUID budgetLineId, BigDecimal amountExVat, String sourceType, String sourceRef,
                String description, LocalDate date, String idempotencyKey, UUID actorId, String actorName);

    /** Live projects the signed-in person may see, each with its budget lines, for a "charge to project" picker. */
    List<Target> targets(TenantId tenantId);
}
