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
}
