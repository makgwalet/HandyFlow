package za.co.handyflow.platform.contracting.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Something that happened to a contract, for other modules (and, later, webhooks) to react to. Published inside the transaction
 * that made the change, so a listener that wants the committed state uses {@code @TransactionalEventListener}.
 */
public record ContractLifecycleEvent(UUID tenantId, UUID contractId, String contractNumber, Type type, UUID partyId, Instant occurredAt) {

    public enum Type {
        CREATED,        // a contract was made
        SENT,           // sent for signing
        PARTY_SIGNED,   // one party signed (partyId says who)
        EXECUTED,       // everyone signed
        DECLINED,       // a signer declined; the contract is closed
        WITHDRAWN,      // the sender withdrew the signing request
        TERMINATED,     // a signed contract was ended early
        EXPIRED         // a signed contract passed its end date
    }

    public static ContractLifecycleEvent of(UUID tenantId, UUID contractId, String number, Type type, UUID partyId) {
        return new ContractLifecycleEvent(tenantId, contractId, number, type, partyId, Instant.now());
    }
}
