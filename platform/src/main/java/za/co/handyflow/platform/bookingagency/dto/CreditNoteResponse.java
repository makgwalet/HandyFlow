package za.co.handyflow.platform.bookingagency.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record CreditNoteResponse(UUID id, UUID invoiceId, String creditNumber, LocalDate issueDate, String reason,
                                 BigDecimal subtotal, BigDecimal vatAmount, BigDecimal total, String createdByName, Instant createdAt) {}
