package za.co.handyflow.platform.events.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.paymentevents.PaymentEventMatcher;

import java.util.UUID;

/**
 * Events says which payment notifications are its own (patch 1019): a reference is Events' when the same company has an event payment, or a
 * refund of one, with that provider reference and the same provider (compared without regard to capitals).
 *
 * <p>Read only. It changes no payment, refund or booking: the payment notification intake records the owner and nothing more. Whether a
 * provider's reference field is the one stored in provider_ref depends on how the endpoint's reference path was set up, so a notification whose
 * reference is not stored by Events is simply not matched.
 */
@Component
@RequiredArgsConstructor
public class EventsPaymentEventMatcher implements PaymentEventMatcher {

    public static final String MODULE = "EVENTS";

    private final JdbcTemplate jdbc;

    @Override
    public String module() { return MODULE; }

    @Override
    public boolean owns(UUID tenantId, String provider, String paymentReference) {
        if (tenantId == null || provider == null || provider.isBlank() || paymentReference == null || paymentReference.isBlank()) return false;
        Boolean found = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM event_payments p WHERE p.tenant_id = ? AND p.provider_ref = ? AND upper(p.provider) = upper(?))"
                        + " OR EXISTS (SELECT 1 FROM event_refunds r JOIN event_payments p ON p.id = r.payment_id"
                        + " WHERE r.tenant_id = ? AND r.provider_ref = ? AND p.tenant_id = r.tenant_id AND upper(p.provider) = upper(?))",
                Boolean.class, tenantId, paymentReference, provider, tenantId, paymentReference, provider);
        return Boolean.TRUE.equals(found);
    }
}
