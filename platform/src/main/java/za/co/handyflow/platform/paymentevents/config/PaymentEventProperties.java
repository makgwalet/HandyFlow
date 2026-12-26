package za.co.handyflow.platform.paymentevents.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Settings for the payment notification receiver (patch 1017). {@code publicEnabled} is false by default: while it is false the public address
 * answers "not found" to everything, so no outside call reaches the intake. Switch on only after reading docs/platform/PAYMENT_EVENT_INTAKE.md.
 */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "handyflow.payment-events")
public class PaymentEventProperties {
    private boolean publicEnabled = false;
    /** False means the background sweep that matches new events does nothing; the "Run matching" button still works. */
    private boolean matchEnabled = false;
    /** False means the daily clearing of old stored bodies does nothing. Clearing cannot be undone, so it is off until you switch it on. */
    private boolean retentionEnabled = false;
    /** Days after an event was closed before its stored body text is cleared (owner decision: 365). */
    private int retentionDays = 365;
    /** False means applying a matched notification to a payment is refused. It also needs a provider check, and none exists yet. */
    private boolean applyEnabled = false;
}
