package za.co.handyflow.platform.catalogue.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import za.co.handyflow.platform.admin.ModuleTierFacade;
import za.co.handyflow.platform.catalogue.domain.model.EntitlementRules;
import za.co.handyflow.platform.catalogue.domain.model.EntitlementRules.Feature;
import za.co.handyflow.platform.catalogue.domain.model.EntitlementRules.Mode;
import za.co.handyflow.platform.catalogue.domain.model.EntitlementRules.Tier;
import za.co.handyflow.platform.catalogue.domain.repository.CatalogueItemRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Arrays;
import java.util.List;

/**
 * Checks what the tenant's Catalogue plan allows. Controlled by {@code handyflow.catalogue.entitlements}: {@code off}
 * (default, nothing is checked), {@code report} (a problem is logged as CATALOGUE-ENTITLEMENT-REPORT, nothing is refused)
 * or {@code enforce} (refused with 402). A tenant with no assigned tier is unlimited in every mode.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CatalogueEntitlements {

    private final CatalogueItemRepository itemRepository;

    @Autowired(required = false)
    private ModuleTierFacade tierFacade;

    @Value("${handyflow.catalogue.entitlements:off}")
    private String modeSetting = "off";

    /** What the plan page shows. {@code skuCap} is null when unlimited. */
    public record Status(String tier, String mode, long skusUsed, Integer skuCap, Integer priceListCap, Integer channelCap, List<String> features) {}

    public Mode mode() { return Mode.of(modeSetting); }

    @Transactional(readOnly = true)
    public Tier tier(TenantId tenantId) {
        if (tierFacade == null) return Tier.UNTIERED;
        return EntitlementRules.tier(tierFacade.currentTier(tenantId.getValue(), EntitlementRules.MODULE_KEY).orElse(null));
    }

    @Transactional(readOnly = true)
    public Status status(TenantId tenantId) {
        Tier t = tier(tenantId);
        return new Status(t == Tier.UNTIERED ? "None" : t.label(), mode().name().toLowerCase(), itemRepository.countSkus(tenantId),
                t.unlimited() ? null : t.skuCap(), t.priceListCap() == Integer.MAX_VALUE ? null : t.priceListCap(),
                t.channelCap() == Integer.MAX_VALUE ? null : t.channelCap(),
                Arrays.stream(Feature.values()).filter(f -> EntitlementRules.allows(t, f)).map(Feature::label).toList());
    }

    /** Refuses when the plan does not include the feature. */
    @Transactional(readOnly = true)
    public void requireFeature(TenantId tenantId, Feature feature) {
        if (mode() == Mode.OFF) return;
        outcome(tenantId, EntitlementRules.featureProblem(tier(tenantId), feature));
    }

    /** Refuses when {@code adding} more items or variants would pass the plan's cap. */
    @Transactional(readOnly = true)
    public void requireSkus(TenantId tenantId, long adding) {
        if (mode() == Mode.OFF) return;
        Tier t = tier(tenantId);
        if (t.unlimited()) return;
        outcome(tenantId, EntitlementRules.skuProblem(t, itemRepository.countSkus(tenantId), adding));
    }

    /** Refuses another price list beyond the plan's number. {@code existing} counts the default list. */
    public void requirePriceList(TenantId tenantId, long existing) {
        if (mode() == Mode.OFF) return;
        outcome(tenantId, EntitlementRules.priceListProblem(tier(tenantId), existing));
    }

    public void requireChannel(TenantId tenantId, long existing) {
        if (mode() == Mode.OFF) return;
        outcome(tenantId, EntitlementRules.channelProblem(tier(tenantId), existing));
    }

    private void outcome(TenantId tenantId, String problem) {
        if (problem == null) return;
        if (mode() == Mode.ENFORCE) throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED, problem);
        log.warn("CATALOGUE-ENTITLEMENT-REPORT tenant={} {}", tenantId, problem);
    }
}
