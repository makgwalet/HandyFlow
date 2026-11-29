package za.co.handyflow.platform.accounting.dto;

/**
 * What "undo the booking" did: {@code REVERSAL_DRAFTED} (a reversal now waits for a second person to post it) or
 * {@code UNMATCHED} (the journal was already reversed, so the line is free again).
 */
public record UndoBookingResponse(String outcome, String message, String reversalNumber, BankTransactionResponse line) {}
