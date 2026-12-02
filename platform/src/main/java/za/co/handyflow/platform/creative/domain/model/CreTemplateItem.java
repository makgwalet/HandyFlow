package za.co.handyflow.platform.creative.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.UUID;

/** One task of a template. {@code stage} groups tasks into a milestone; {@code dayOffset} is the days after the start date the task is due. */
@Entity
@Table(name = "cre_template_items")
@Getter
@NoArgsConstructor(access = lombok.AccessLevel.PROTECTED)
public class CreTemplateItem {

    @Id private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "template_id", nullable = false) private UUID templateId;
    private String stage;
    @Column(nullable = false) private String title;
    @Column(name = "estimated_hours", precision = 7, scale = 2) private BigDecimal estimatedHours;
    @Column(name = "day_offset") private Integer dayOffset;
    @Column(name = "sort_order") private int sortOrder;

    public static CreTemplateItem create(TenantId tenantId, UUID templateId, String stage, String title, BigDecimal estimatedHours, Integer dayOffset, int sortOrder) {
        CreTemplateItem i = new CreTemplateItem();
        i.tenantId = tenantId;
        i.templateId = templateId;
        i.stage = stage;
        i.title = title;
        i.estimatedHours = estimatedHours;
        i.dayOffset = dayOffset;
        i.sortOrder = sortOrder;
        return i;
    }
}
