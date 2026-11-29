package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.catalogue.CatalogueFacade;
import za.co.handyflow.platform.invoicing.dto.AddLineItemRequest;
import za.co.handyflow.platform.shared.BusinessCalendar;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;

/**
 * Decides the VAT rate a document line is saved with, from the company's own VAT setting on today's business day and not
 * from what the request says (see {@link DocumentRules#lineRate}). Every place that stores a quote or invoice line uses it.
 */
@Component
@RequiredArgsConstructor
public class DocumentVatPolicy {

    private final VatSettingService vatSettings;
    private final CatalogueFacade catalogueFacade;
    private final BusinessCalendar calendar;

    /** The rate to store for {@code req}; throws IllegalArgumentException when a registered company is asked for an odd rate. */
    public BigDecimal rateFor(TenantId tenantId, AddLineItemRequest req) {
        var treatment = vatSettings.treatment(tenantId, calendar.today(tenantId));
        BigDecimal catalogueRate = req.catalogueItemId() == null ? null
                : catalogueFacade.findItemById(tenantId, req.catalogueItemId()).map(i -> i.vatRate()).orElse(null);
        return DocumentRules.lineRate(treatment.registered(), treatment.ratePercent(), req.vatRate(), catalogueRate);
    }

    /** The requests as rule lines, for checking the document before anything is saved. */
    public static List<DocumentRules.Line> asLines(List<AddLineItemRequest> lines) {
        if (lines == null) return List.of();
        return lines.stream()
                .map(l -> new DocumentRules.Line(l.description(), l.unit(), l.quantity(), l.unitPrice(), l.vatRate() == null ? BigDecimal.ZERO : l.vatRate()))
                .toList();
    }
}
