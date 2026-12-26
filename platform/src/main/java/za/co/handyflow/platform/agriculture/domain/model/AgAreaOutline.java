package za.co.handyflow.platform.agriculture.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.agriculture.domain.rules.AgOutlineRules;
import za.co.handyflow.platform.agriculture.domain.rules.AgOutlineRules.Point;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The shape of one production area on the map: its corners in order and the area they enclose. One per area; drawing again replaces it.
 * The area's typed size is never touched; the mapped area is kept here only to compare. See
 * docs/agriculture/AGRICULTURE-AREA-OUTLINES-2026-12-26.md.
 */
@Entity
@Table(name = "ag_area_outlines")
@EntityListeners(AgAuditListener.class)
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AgAreaOutline implements AgAudited {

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

    @Column(name = "area_id", nullable = false)
    private UUID areaId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String points;

    @Column(name = "point_count", nullable = false)
    private int pointCount;

    @Column(name = "area_hectares", nullable = false, precision = 14, scale = 2)
    private BigDecimal areaHectares;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    private Long version;

    /** The corners are checked and cleaned by {@link AgOutlineRules#clean} before anything is stored. */
    public static AgAreaOutline create(TenantId tenantId, UUID farmId, UUID areaId, List<Point> corners) {
        if (tenantId == null) throw new IllegalArgumentException("tenantId is required");
        if (farmId == null) throw new IllegalArgumentException("farmId is required");
        if (areaId == null) throw new IllegalArgumentException("areaId is required");
        AgAreaOutline o = new AgAreaOutline();
        o.tenantId = tenantId;
        o.farmId = farmId;
        o.areaId = areaId;
        o.createdAt = Instant.now();
        o.replace(corners);
        return o;
    }

    public void replace(List<Point> corners) {
        List<Point> clean = AgOutlineRules.clean(corners);
        this.points = AgOutlineRules.toText(clean);
        this.pointCount = clean.size();
        this.areaHectares = AgOutlineRules.areaHectares(clean);
        this.updatedAt = Instant.now();
    }

    public List<Point> corners() { return AgOutlineRules.fromText(points); }
}
