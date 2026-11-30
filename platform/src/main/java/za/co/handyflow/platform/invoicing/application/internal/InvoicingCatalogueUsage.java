package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.catalogue.CatalogueUsage;
import za.co.handyflow.platform.invoicing.domain.repository.QuoteItemUseRepository;
import za.co.handyflow.platform.invoicing.domain.repository.ScheduleItemUseRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Tells the catalogue where invoicing still uses an item, so it is not deleted from under an open quote or a running schedule. */
@Component
@RequiredArgsConstructor
class InvoicingCatalogueUsage implements CatalogueUsage {

    private static final PageRequest FEW = PageRequest.of(0, 3);

    private final QuoteItemUseRepository quotes;
    private final ScheduleItemUseRepository schedules;

    @Override
    public List<String> openUses(TenantId tenantId, UUID itemId) {
        List<String> out = new ArrayList<>();
        for (String n : quotes.openQuoteNumbers(tenantId, itemId, FEW)) out.add("open quote " + n);
        for (String t : schedules.runningScheduleTitles(tenantId, itemId, FEW)) out.add("recurring schedule '" + t + "'");
        return out;
    }
}
