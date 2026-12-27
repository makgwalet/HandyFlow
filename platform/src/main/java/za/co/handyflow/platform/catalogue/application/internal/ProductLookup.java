package za.co.handyflow.platform.catalogue.application.internal;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.ListQuery;
import za.co.handyflow.platform.shared.LookupProvider;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Set;
import java.util.UUID;

/** Products and services to choose from, for everybody who may see the list of items. */
@Component
class ProductLookup implements LookupProvider {

    @Override public String kind() { return "products"; }

    @Override public boolean mayRead(TenantId tenant, Set<String> held, UUID user) {
        // The same as GET /catalogue/items, which the invoice and the till use.
        return LookupProvider.any(held, "INVOICE_CREATE", "POS_READ", "POS_MANAGE", "POS_SELL", "CATALOGUE_READ", "CATALOGUE_WRITE", "SETTINGS_MANAGE", "CATALOGUE_APPROVE", "CATALOGUE_ADMIN",
                "CATALOGUE_EXPORT", "CATALOGUE_IMPORT", "CATALOGUE_PUBLISH", "CATALOGUE_PRICE_READ", "CATALOGUE_PRICE_WRITE", "CATALOGUE_PRICE_APPROVE");
    }

    @Override public Lookup lookup(TenantId tenant, Set<String> held, UUID user) {
        return new Lookup(ListQuery.of("catalogue_items", tenant).and("r.deleted_at IS NULL").search("r.name", "r.sku", "r.barcode").by("name", ListQuery.Key.text("r.name")),
                "r.name", "concat_ws(' · ', r.sku, r.variant_label, r.unit)", "r.status", "r.status = 'ACTIVE' AND r.is_active");
    }
}
