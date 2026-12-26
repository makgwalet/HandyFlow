package za.co.handyflow.platform.agriculture.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.agriculture.domain.rules.AgBudgetRules;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** One budget amount: money planned for a category, for one enterprise (or for "no enterprise" when {@code enterpriseId} is null). No setters: a line is replaced, never edited. */
@Entity
@Table(name = "ag_budget_lines")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgBudgetLine {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "budget_id", nullable = false)
    private UUID budgetId;

    @Column(name = "enterprise_id")
    private UUID enterpriseId;

    @Column(nullable = false)
    private String category;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    public static AgBudgetLine create(TenantId tenantId, UUID budgetId, UUID enterpriseId, String category, BigDecimal amount) {
        if (tenantId == null || budgetId == null) throw new IllegalArgumentException("tenantId and budgetId are required");
        AgBudgetLine l = new AgBudgetLine();
        l.tenantId = tenantId;
        l.budgetId = budgetId;
        l.enterpriseId = enterpriseId;
        l.category = AgBudgetRules.category(category);
        l.amount = AgBudgetRules.amount(amount);
        l.createdAt = Instant.now();
        return l;
    }
}
