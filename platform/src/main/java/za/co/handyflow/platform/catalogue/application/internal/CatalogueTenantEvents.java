package za.co.handyflow.platform.catalogue.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantCreatedEvent;

/**
 * Sets up a new tenant's catalogue (standard units and the Retail price list) when the tenant is created, so the first
 * screen opens on data that already exists. A failure here is only logged: the same defaults are still created on first
 * use, so a tenant is never left without them.
 */
@Slf4j
@Component
@RequiredArgsConstructor
class CatalogueTenantEvents {

    private final CatalogueStructureService structure;
    private final CataloguePricingService pricing;

    @ApplicationModuleListener
    void onTenantCreated(TenantCreatedEvent event) {
        try {
            structure.seedStandardUnits(event.tenantId());
            pricing.defaultListId(event.tenantId());
            log.info("Catalogue defaults ready tenant={}", event.tenantId());
        } catch (RuntimeException e) {
            log.warn("Catalogue defaults not created at sign-up, they will be created on first use tenant={}: {}", event.tenantId(), e.toString());
        }
    }
}
