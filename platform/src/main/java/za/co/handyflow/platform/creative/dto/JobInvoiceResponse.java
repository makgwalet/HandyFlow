package za.co.handyflow.platform.creative.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** The invoice just raised (a draft in Invoicing), what share of the quote is now invoiced, and the job's status afterwards. */
public record JobInvoiceResponse(
        UUID invoiceId,
        BigDecimal billedPercent,
        BigDecimal remainingPercent,
        String jobStatus
) {}
