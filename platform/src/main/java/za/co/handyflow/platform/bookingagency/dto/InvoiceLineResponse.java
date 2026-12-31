package za.co.handyflow.platform.bookingagency.dto;

import java.math.BigDecimal;

public record InvoiceLineResponse(String description, String unit, BigDecimal quantity, BigDecimal unitPrice, BigDecimal amount,
                                  String vatType, BigDecimal vatRate, BigDecimal vatAmount, String vatReason) {}
