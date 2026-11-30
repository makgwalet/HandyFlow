package za.co.handyflow.platform.invoicing.application.internal;

import org.springframework.stereotype.Component;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.invoicing.dto.AddLineItemRequest;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;

/** Checks the catalogue lines of a quote or invoice before it is saved (see {@link CatalogueSaleRules}). */
@Component
public class CatalogueSaleCheck {

    private final CatalogueFacade catalogueFacade;

    public CatalogueSaleCheck(CatalogueFacade catalogueFacade) { this.catalogueFacade = catalogueFacade; }

    /** The first problem among the catalogue lines, or null. Free-text lines are not checked. */
    public String problem(TenantId tenantId, List<AddLineItemRequest> lines, boolean foreign) {
        if (lines == null) return null;
        for (AddLineItemRequest l : lines) {
            if (l.catalogueItemId() == null) continue;
            var terms = catalogueFacade.saleTerms(tenantId, l.catalogueItemId());
            if (terms.isEmpty()) continue;
            String p = CatalogueSaleRules.problem(terms.get().name(), terms.get().status(), terms.get().minPrice(), l.unitPrice(), l.discountPercent(), foreign);
            if (p != null) return p;
        }
        return null;
    }
}
