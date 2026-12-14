package za.co.handyflow.platform.bookingagency.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A credit note as the client sees it. It leaves out which member of staff made it. */
public record PortalCreditNoteResponse(UUID id, UUID invoiceId, String invoiceNumber, String creditNumber, LocalDate issueDate, String reason, BigDecimal total) {}
