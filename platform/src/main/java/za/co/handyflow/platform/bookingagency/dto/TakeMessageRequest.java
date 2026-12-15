package za.co.handyflow.platform.bookingagency.dto;

/** A message taken for a client. Plain strings: {@code MessageRules.problem} says what is wrong, in words the person can act on. */
public record TakeMessageRequest(String callerName, String callerPhone, String callerEmail, String body, String urgency) {}
