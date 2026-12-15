package za.co.handyflow.platform.bookingagency.dto;

import java.math.BigDecimal;
import java.util.List;

/** What an invoice for a period would contain, before it is made. problem is null when it can be generated. */
public record InvoicePreviewResponse(
        long billableBookings, Integer includedBookings, long extraBookings, List<InvoiceLineResponse> lines, BigDecimal subtotal, String problem,
        long billableContacts, long extraContacts, long handledMinutes
) {
}
