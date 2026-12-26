package za.co.handyflow.platform.paymentevents;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Asks a payment provider, from our server, whether it really received a payment (patch 1024). A notification alone is never enough to apply a payment:
 * the browser return page and the notification can both be wrong or forged. One implementation per provider, registered as a Spring bean.
 * No provider check exists yet, so applying is refused for every provider until one is added.
 *
 * <p>It may call the provider over the network, so it is called outside any database transaction. It must not change anything here, and must
 * never log the reference, the amount, a key or a response body. If it cannot tell, it throws and nothing is applied.
 */
public interface PaymentEventVerifier {

    /** The provider code this check is for, as stored on the endpoint (compared without regard to capitals). */
    String provider();

    /** True only when the provider itself says this payment, for exactly this amount, was received. */
    boolean confirmsPaid(UUID tenantId, String paymentReference, BigDecimal amount);
}
