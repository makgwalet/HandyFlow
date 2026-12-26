package za.co.handyflow.platform.payments.paystack;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import za.co.handyflow.platform.payments.PaymentProvider.Event;
import za.co.handyflow.platform.payments.PaymentProvider.EventKind;
import za.co.handyflow.platform.payments.PaymentProvider.NotGenuine;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;

/**
 * Reads {@code {"event": ..., "data": {...}}}. Paystack sends no event id, so the key is the event name with the id of the payment or refund, and without
 * such an id the hash of the body. A repeated delivery has the same body and so the same key.
 */
final class PaystackEvents {

    /** What may be kept. Names, e-mail addresses, the card, its token and our own metadata are not on it. */
    private static final Set<String> KEEP = Set.of("event", "data", "id", "domain", "status", "reference", "transaction_reference", "refund_reference", "transaction", "amount", "currency",
            "gateway_response", "paid_at", "created_at", "channel", "fees", "processor", "refunded_at", "expected_at", "reason", "resolution", "category", "dueAt", "resolvedAt");

    private PaystackEvents() {}

    static Event read(JsonNode root, byte[] body) {
        String type = PaystackProvider.text(root, "event");
        JsonNode d = root.path("data");
        if (type == null || !type.matches("[A-Za-z._-]{1,60}") || !d.isObject()) throw new NotGenuine("not an event");
        EventKind kind = type.startsWith("charge.dispute.") ? EventKind.DISPUTE : type.startsWith("refund.") ? EventKind.REFUND : type.equals("charge.success") ? EventKind.PAYMENT : EventKind.OTHER;
        String id = PaystackProvider.text(d, "id");
        String reference = switch (kind) {
            case REFUND -> PaystackProvider.text(d, "transaction_reference");
            case DISPUTE -> PaystackProvider.text(d.path("transaction"), "reference");
            default -> PaystackProvider.text(d, "reference");
        };
        String domain = PaystackProvider.text(d, "domain");
        return new Event(type + ":" + (id != null && id.matches("[A-Za-z0-9_-]{1,60}") ? id : hash(body)), type, kind, reference != null && reference.length() <= 100 ? reference : null,
                domain == null ? null : domain.equals("live"), kind == EventKind.REFUND ? PaystackProvider.refundState(type.substring("refund.".length())) : null,
                kind == EventKind.REFUND ? id : null, kind == EventKind.REFUND ? PaystackProvider.rand(d.path("amount")) : null, redact(root).toString());
    }

    /** Keeps the listed fields and says "[removed]" for the rest, so that it is seen that something was there. */
    static JsonNode redact(JsonNode n) {
        if (!n.isObject()) return n.isArray() ? new ObjectMapper().createArrayNode() : n;
        ObjectNode out = new ObjectMapper().createObjectNode();
        n.fields().forEachRemaining(f -> {
            if (!KEEP.contains(f.getKey())) { if (!f.getValue().isNull()) out.put(f.getKey(), "[removed]"); }
            else out.set(f.getKey(), redact(f.getValue()));
        });
        return out;
    }

    private static String hash(byte[] body) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(body)); } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
