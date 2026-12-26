package za.co.handyflow.platform.paymentevents.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.paymentevents.PaymentEventMatcher;
import za.co.handyflow.platform.paymentevents.PaymentEventVerifier;
import za.co.handyflow.platform.paymentevents.config.PaymentEventProperties;
import za.co.handyflow.platform.paymentevents.domain.rules.PaymentEventRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Applies a matched payment notification to the payment it belongs to (patch 1024), after a person with the right has confirmed it (owner decision,
 * 26 Dec 2026: one person; only "mark paid"; refunds and reversals are never applied here).
 *
 * <p>Order matters. (1) Read and check, no lock. (2) Ask the provider, outside any database transaction, whether it really received exactly this amount;
 * with no provider check for the provider, or with no answer, nothing happens. (3) Lock the event, check everything again, hand the payment to the
 * module that owns it (which keeps its own rules and may still flag it for a refund decision), and close the event, in one transaction.
 * Switched off by default. The stored body, hash and reference are never changed; only how the event was handled is.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PaymentEventApplyService {

    private final JdbcTemplate jdbc;
    private final PaymentEventAdminService admin;
    private final PaymentEventProperties properties;
    private final ObjectProvider<PaymentEventMatcher> matchers;
    private final ObjectProvider<PaymentEventVerifier> verifiers;
    private final TransactionTemplate tx;

    public record Applied(PaymentEventAdminService.EventRow event, String outcome) {}

    private record Plan(String provider, String reference, String module, String bodySha256, BigDecimal amount) {}

    public Applied apply(TenantId tenantId, UUID id, UUID actor) {
        if (actor == null) throw new AccessDeniedException("Your user could not be identified, so this cannot be recorded.");
        if (!properties.isApplyEnabled()) throw new HandyFlowException("Applying payment notifications is switched off.", HttpStatus.CONFLICT, "PAYMENT_EVENT_APPLY_OFF");
        UUID t = tenantId.getValue();

        Plan plan = tx.execute(s -> plan(tenantId, id));

        PaymentEventVerifier verifier = verifiers.orderedStream().filter(v -> plan.provider().equalsIgnoreCase(v.provider())).findFirst()
                .orElseThrow(() -> new HandyFlowException("There is no provider check for " + plan.provider() + " yet, so nothing was applied.", HttpStatus.CONFLICT, "PAYMENT_EVENT_NO_PROVIDER_CHECK"));
        boolean confirmed;
        try {
            confirmed = verifier.confirmsPaid(t, plan.reference(), plan.amount());
        } catch (RuntimeException ex) {
            log.warn("[PaymentEvents] The provider check failed event={} type={}", id, ex.getClass().getSimpleName());
            throw new HandyFlowException("The provider could not be asked just now, so nothing was applied. Try again later.", HttpStatus.BAD_GATEWAY, "PAYMENT_EVENT_PROVIDER_CHECK_FAILED");
        }
        if (!confirmed) throw new HandyFlowException("The provider did not confirm this payment, so nothing was applied.", HttpStatus.CONFLICT, "PAYMENT_EVENT_NOT_CONFIRMED");

        return tx.execute(s -> applyLocked(tenantId, id, actor, plan));
    }

    private Plan plan(TenantId tenantId, UUID id) {
        PaymentEventAdminService.EventDetail d = admin.event(tenantId, id);
        PaymentEventAdminService.EventRow e = d.event();
        PaymentEventRules.Proposal p = d.proposal();
        String problem = PaymentEventRules.applyProblem(e.handling(), e.matchedModule(), p == null ? null : p.kind(), d.redactedBody() != null);
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, "PAYMENT_EVENT_APPLY");
        if (e.paymentReference() == null || p.amount() == null) throw new HandyFlowException("The payment or the amount could not be read, so nothing was applied.", HttpStatus.CONFLICT, "PAYMENT_EVENT_APPLY");
        return new Plan(e.provider(), e.paymentReference(), e.matchedModule(), e.bodySha256(), p.amount());
    }

    private Applied applyLocked(TenantId tenantId, UUID id, UUID actor, Plan before) {
        UUID t = tenantId.getValue();
        List<String> cur = jdbc.query("SELECT handling FROM payment_events WHERE id = ? AND tenant_id = ? FOR UPDATE", (rs, i) -> rs.getString(1), id, t);
        if (cur.isEmpty()) throw new HandyFlowException("That event was not found.", HttpStatus.NOT_FOUND, "PAYMENT_EVENT_NOT_FOUND");
        Plan now = plan(tenantId, id);
        if (!before.provider().equals(now.provider()) || !before.reference().equals(now.reference()) || !before.module().equals(now.module())
                || before.amount().compareTo(now.amount()) != 0)
            throw new HandyFlowException("The payment changed while it was being checked, so nothing was applied.", HttpStatus.CONFLICT, "PAYMENT_EVENT_APPLY");
        PaymentEventMatcher module = matchers.orderedStream().filter(m -> now.module().equals(m.module())).findFirst()
                .orElseThrow(() -> new HandyFlowException("The module that owns this payment is not installed.", HttpStatus.CONFLICT, "PAYMENT_EVENT_APPLY"));
        PaymentEventMatcher.PaidResult r = module.applyPaid(t, now.provider(), now.reference(), "pe:" + id, now.amount(), now.bodySha256())
                .orElseThrow(() -> new HandyFlowException("The module that owns this payment could not apply it, so nothing was changed.", HttpStatus.CONFLICT, "PAYMENT_EVENT_APPLY"));
        String outcome = r.outcome();
        int n = jdbc.update("UPDATE payment_events SET handling = 'DONE', handled_by = ?, handled_at = now(), handled_note = ?, applied_by = ?, applied_at = now(), apply_outcome = ? "
                + "WHERE id = ? AND tenant_id = ? AND handling = 'MATCHED'", actor, "Applied after confirmation: " + outcome, actor, outcome, id, t);
        if (n != 1) throw new HandyFlowException("The event changed while it was being applied, so nothing was applied.", HttpStatus.CONFLICT, "PAYMENT_EVENT_APPLY");
        jdbc.update("INSERT INTO audit_events (tenant_id, actor_type, actor_id, action, item_type, item_id, after_json) VALUES (?, 'STAFF', ?, 'PAYMENT_EVENT_APPLIED', 'PAYMENT_EVENT', ?, ?::jsonb)",
                t, actor, id, "{\"module\":\"" + now.module() + "\",\"outcome\":\"" + outcome + "\"}");
        log.warn("[PaymentEvents] PAYMENT_EVENT_APPLIED tenant={} by={} event={} module={} outcome={}", t, actor, id, now.module(), outcome);
        return new Applied(admin.event(tenantId, id).event(), outcome);
    }
}
