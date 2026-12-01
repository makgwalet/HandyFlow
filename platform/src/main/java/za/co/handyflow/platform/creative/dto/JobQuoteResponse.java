package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** The quote raised for a job. {@code status} is the quote's own status in Invoicing, empty when the quote has since been deleted there. */
public record JobQuoteResponse(
        UUID quoteId,
        String quoteNumber,
        String status,
        BigDecimal subtotal,
        BigDecimal vatTotal,
        BigDecimal total,
        String inclusions,
        String exclusions,
        Integer includedRevisions
) {}
