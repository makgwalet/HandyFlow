package za.co.handyflow.platform.catalogue.domain.model;

import jakarta.persistence.*;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

/** An extra barcode that finds the same item at the till: a case, an inner pack, a supplier's code. */
@Getter
@Entity
@Table(name = "catalogue_item_barcodes")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CatalogueItemBarcode {

    @Id
    private UUID id = UUID.randomUUID();

    @Embedded
    @AttributeOverride(name = "value", column = @Column(name = "tenant_id", nullable = false))
    private TenantId tenantId;

    @Column(name = "item_id", nullable = false, updatable = false)
    private UUID itemId;

    @Column(name = "barcode", nullable = false, length = 40)
    private String barcode;

    @Column(name = "note", length = 60)
    private String note;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt = Instant.now();

    @Column(name = "created_by", updatable = false)
    private UUID createdBy;

    public static CatalogueItemBarcode of(TenantId tenantId, UUID itemId, String barcode, String note, UUID by) {
        var x = new CatalogueItemBarcode();
        x.tenantId = tenantId;
        x.itemId = itemId;
        x.barcode = barcode;
        x.note = note;
        x.createdBy = by;
        return x;
    }
}
