package za.co.handyflow.platform.invoicing.dto;

/** What "email the invoice" did: who it went to, so the screen can say so. */
public record InvoiceSentResponse(String invoiceNumber, String sentTo) {}
