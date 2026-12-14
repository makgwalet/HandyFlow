package za.co.handyflow.platform.bookingagency.dto;

import jakarta.validation.constraints.Size;

public record VoidInvoiceRequest(@Size(max = 300) String reason) {}
