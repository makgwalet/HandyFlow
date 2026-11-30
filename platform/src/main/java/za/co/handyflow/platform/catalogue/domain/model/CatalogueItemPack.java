package za.co.handyflow.platform.catalogue.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** A way the item is bought or sold in bulk: a name and how many of its own unit it holds. */
@Getter
@Entity
@Table(name = "catalogue_item_packs")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CatalogueItemPack {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "name", nullable = false, length = 40)
    private String name;

    @Column(name = "quantity", nullable = false, precision = 14, scale = 3)
    private BigDecimal quantity;

    @Column(name = "price", precision = 14, scale = 2)
    private BigDecimal price;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    public static CatalogueItemPack of(TenantId tenantId, UUID itemId, String name, BigDecimal quantity, BigDecimal price, UUID by) {
        var x = new CatalogueItemPack();
        x.tenantId = tenantId;
        x.itemId = itemId;
        x.name = name;
        x.quantity = quantity;
        x.price = price;
        x.createdBy = by;
        return x;
    }
}
