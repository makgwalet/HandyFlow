package za.co.handyflow.platform.desk.dto;

/** A warning sent when a ticket has used {@code percent} of its first-response or resolution time. */
public record EscalationRuleDto(String clock, int percent, String notifyTarget) {}
