package za.co.handyflow.platform.payments.application.internal;

import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.payments.PaymentOwner;
import za.co.handyflow.platform.payments.PaymentProvider;
import za.co.handyflow.platform.payments.PaymentProvider.NoAnswer;
import za.co.handyflow.platform.payments.PaymentProvider.Outcome;
import za.co.handyflow.platform.payments.PaymentProvider.RefundState;
import za.co.handyflow.platform.payments.PaymentProvider.State;
import za.co.handyflow.platform.payments.Payments;
import za.co.handyflow.platform.payments.application.internal.PaymentStore.Card;
import za.co.handyflow.platform.payments.application.internal.PaymentStore.Row;
import za.co.handyflow.platform.payments.domain.PaymentRules;
import za.co.handyflow.platform.payments.domain.PaymentRules.Decision;
import za.co.handyflow.platform.payments.domain.PaymentRules.Step;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Every payment goes the same way: a row first, then the provider, then {@link #settle} with what the provider says. The provider is never called inside a
 * transaction. The webhook, the browser coming back and the sweep only lead to {@link #settle} as well, so it does not matter which comes first or twice.
 */
@Slf4j
@Service
class PaymentService implements Payments {

    static final String CARD_CHECK = "CARD_CHECK";
    static final BigDecimal CARD_CHECK_AMOUNT = new BigDecimal("1.00");

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final PaymentStore store;
    private final PaymentSettings settings;
    private final List<PaymentOwner> owners;
    private final PlatformStaffFacade staff;
    private final Clock clock;

    PaymentService(JdbcTemplate jdbc, TransactionTemplate tx, PaymentStore store, PaymentSettings settings, List<PaymentOwner> owners, PlatformStaffFacade staff, Clock clock) {
        this.jdbc = jdbc;
        this.tx = tx;
        this.store = store;
        this.settings = settings;
        this.owners = owners;
        this.staff = staff;
        this.clock = clock;
    }

    // ── The company ──────────────────────────────────────────────────────────────

    @Override public boolean available() { return settings.provider().isPresent(); }

    @Override
    public Method method(UUID tenantId) {
        if (!available()) return null;
        Card c = store.card(tenantId, provider().code(), provider().live());
        return c == null ? null : new Method(c.id(), c.brand(), c.last4(), c.savedAt());
    }

    @Override
    public Session startSession(UUID tenantId, String ownerKind, UUID ownerId, BigDecimal amount, String email, String returnUrl, boolean consent, UUID user) {
        PaymentProvider p = provider();
        boolean check = ownerId == null;
        if (check && !consent) throw bad("Agree that the card may be charged before you save it", "CONSENT_REQUIRED");
        Row row = row(tenantId, check ? CARD_CHECK : ownerKind, ownerId, "SESSION", false, p, check ? CARD_CHECK_AMOUNT : amount, null, consent, email, user);
        tx.executeWithoutResult(s -> store.insert(row, p.code()));
        try {
            return new Session(row.reference(), p.createMethodSession(new PaymentProvider.SessionRequest(row.reference(), row.amount(), row.currency(), email, returnUrl + "?payment=" + row.reference(), row.metadata())).url());
        } catch (NoAnswer e) {
            log.warn("[PAYMENTS] no payment page for {}: {}", row.reference(), e.getMessage());
            throw new HandyFlowException("The payment page could not be opened. Nothing was charged. Please try again", HttpStatus.SERVICE_UNAVAILABLE, "PROVIDER_NO_ANSWER");
        }
    }

    @Override
    public Payment charge(UUID tenantId, String ownerKind, UUID ownerId, BigDecimal amount, boolean automatic, UUID by) {
        PaymentProvider p = provider();
        Card card = store.card(tenantId, p.code(), p.live());
        if (card == null) throw new HandyFlowException("This company has no saved card", HttpStatus.CONFLICT, "NO_PAYMENT_METHOD");
        Row row = row(tenantId, ownerKind, ownerId, "CHARGE", automatic, p, amount, card.id(), false, card.email(), by);
        try {
            tx.executeWithoutResult(s -> store.insert(row, p.code()));
        } catch (DuplicateKeyException e) {
            throw new HandyFlowException("An earlier charge for this has no answer yet. It is checked every few minutes", HttpStatus.CONFLICT, "CHARGE_IN_PROGRESS");
        }
        Outcome o;
        try {
            o = p.charge(new PaymentProvider.ChargeRequest(row.reference(), row.amount(), row.currency(), card.email(), card.token(), row.metadata()));
            // The charge's own answer is not enough to mark something as paid: the provider is asked again by our reference.
            if (o.state() == State.SUCCEEDED) o = p.lookup(row.reference());
        } catch (NoAnswer e) {
            log.warn("[PAYMENTS] no answer for {}: {}", row.reference(), e.getMessage());
            tx.executeWithoutResult(s -> jdbc.update("UPDATE payment_transactions SET status = 'UNKNOWN', checked_at = ? WHERE id = ? AND status = 'CREATED'", store.now(), row.id()));
            return payment(store.byReference(row.reference()));
        }
        settle(row.id(), o);
        return payment(store.byReference(row.reference()));
    }

    @Override
    public Payment check(UUID tenantId, String reference) {
        Row row = store.byReference(reference);
        if (row == null || !row.tenantId().equals(tenantId)) throw PaymentStore.notFound();
        if (PaymentRules.open(row.status()) || "FAILED".equals(row.status())) {
            try { settle(row.id(), provider().lookup(reference)); } catch (NoAnswer e) { log.info("[PAYMENTS] no answer yet for {}", reference); }
        }
        return payment(store.byReference(reference));
    }

    @Override
    public void removeMethod(UUID tenantId, UUID methodId, UUID user) {
        int n = tx.execute(s -> jdbc.update("UPDATE payment_methods SET status = 'REMOVED', removed_by = ?, removed_at = ? WHERE id = ? AND tenant_id = ? AND status = 'ACTIVE'", user, store.now(), methodId, tenantId));
        if (n == 0) throw PaymentStore.notFound();
    }

    @Override public List<Payment> charges(String ownerKind, UUID ownerId) { return store.charges(ownerKind, ownerId).stream().map(PaymentService::payment).toList(); }

    @Override
    public Collection<UUID> withMethod(Collection<UUID> tenants) {
        if (!available() || tenants.isEmpty()) return Set.of();
        return tenants.stream().distinct().filter(t -> jdbc.queryForObject("SELECT count(*) FROM payment_methods WHERE tenant_id = ? AND provider = ? AND live = ? AND status = 'ACTIVE'", Integer.class, t, provider().code(), provider().live()) > 0).toList();
    }

    // ── The one place where a payment changes ────────────────────────────────────

    /** Safe to call at any time, in any order and any number of times with what the provider says. @return the step that was taken */
    Step settle(UUID paymentId, Outcome o) {
        Row[] told = new Row[1];
        Decision[] made = new Decision[1];
        tx.executeWithoutResult(s -> {
            Row p = store.lock(paymentId);
            Decision d = PaymentRules.decide(new PaymentRules.Expected(p.status(), p.amount(), p.currency(), p.live(), p.metadata(), Duration.between(p.createdAt(), clock.instant())), o);
            made[0] = d;
            jdbc.update("UPDATE payment_transactions SET checked_at = ? WHERE id = ?", store.now(), p.id());
            switch (d.step()) {
                case NOTHING -> { }
                case PENDING -> {
                    if (p.actionUrl() == null && o.actionUrl() != null && p.charge()) told[0] = p;
                    jdbc.update("UPDATE payment_transactions SET status = 'PENDING', action_url = COALESCE(?, action_url) WHERE id = ?", o.actionUrl() == null || o.actionUrl().length() > 500 ? null : o.actionUrl(), p.id());
                }
                case FAIL -> {
                    jdbc.update("UPDATE payment_transactions SET status = 'FAILED', failure = ?, settled_at = ?, action_url = NULL WHERE id = ?", cut(d.reason()), store.now(), p.id());
                    if (p.charge()) told[0] = p;
                }
                case REVIEW -> {
                    jdbc.update("UPDATE payment_transactions SET status = 'REVIEW', received_amount = ?, settled_at = ?, action_url = NULL WHERE id = ?", o.amount(), store.now(), p.id());
                    store.review(d.reason(), d.detail() + ". Payment " + p.reference() + " was not put against anything", null, p.id(), p.tenantId());
                }
                case SUCCEED -> { succeed(p, o); if (p.ownerId() != null) told[0] = p; }
            }
        });
        if (told[0] != null) tell(told[0], made[0], o);
        return made[0].step();
    }

    private void succeed(Row p, Outcome o) {
        jdbc.update("UPDATE payment_transactions SET status = 'SUCCEEDED', received_amount = ?, failure = NULL, action_url = NULL, settled_at = ? WHERE id = ?", o.amount(), store.now(), p.id());
        if (p.saveMethod() && o.card() != null) store.saveCard(p, o.card(), provider().code());
        if (CARD_CHECK.equals(p.ownerKind())) {
            insertRefund(p, p.amount(), "R1.00 to check a card that was saved", PlatformStaffFacade.SYSTEM_ID);
            return;
        }
        PaymentOwner owner = owner(p.ownerKind());
        String problem = owner == null ? "NO_OWNER" : owner.paid(new PaymentOwner.Paid(p.tenantId(), p.ownerId(), p.id(), p.reference(), o.amount(), today()));
        if (problem == null) jdbc.update("UPDATE payment_transactions SET allocated = TRUE WHERE id = ?", p.id());
        else store.review("NOT_ALLOCATED", "R" + o.amount() + " was received but not used (" + problem + "). Refund it, or use it for something else", null, p.id(), p.tenantId());
    }

    /** After the commit; a message that fails changes nothing about the money. */
    private void tell(Row p, Decision d, Outcome o) {
        try {
            PaymentOwner owner = owner(p.ownerKind());
            if (owner != null) owner.told(p.tenantId(), p.ownerId(), p.automatic(), d.step() == Step.SUCCEED, d.step() == Step.FAIL ? d.reason() : null, o.actionUrl());
        } catch (RuntimeException e) {
            log.error("[PAYMENTS] no message for payment {}", p.id(), e);
        }
    }

    // ── Refunds ──────────────────────────────────────────────────────────────────

    @Override
    public UUID requestRefund(UUID paymentId, BigDecimal amount, String reason, UUID by, String byEmail) {
        if (reason == null || reason.strip().length() < 10) throw bad("Give a reason of at least 10 characters", "REASON_REQUIRED");
        return tx.execute(s -> {
            Row p = store.lock(paymentId);
            if (p.received() == null) throw bad("No money was received on this payment", "NOT_REFUNDABLE");
            BigDecimal taken = jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM payment_refunds WHERE payment_id = ? AND status NOT IN ('REJECTED', 'FAILED')", BigDecimal.class, paymentId);
            BigDecimal left = p.received().subtract(taken), a = amount == null ? left : amount.setScale(2, RoundingMode.HALF_UP);
            if (a.signum() <= 0) throw bad("There is nothing left to refund", "AMOUNT_INVALID");
            if (a.compareTo(left) > 0) throw bad("At most R" + left + " can still be refunded", "AMOUNT_TOO_HIGH");
            UUID id = insertRefund(p, a, reason.strip(), by);
            staff.audit(by, byEmail, "REQUEST_REFUND", "PAYMENT", p.id().toString(), p.reference(), Map.of("amount", a.toPlainString()));
            return id;
        });
    }

    private UUID insertRefund(Row p, BigDecimal amount, String reason, UUID by) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO payment_refunds (id, payment_id, tenant_id, amount, reason, status, requested_by, requested_at) VALUES (?, ?, ?, ?, ?, 'REQUESTED', ?, ?)", id, p.id(), p.tenantId(), amount, reason, by, store.now());
        return id;
    }

    @Override
    public String decideRefund(UUID refundId, boolean approve, UUID by, String byEmail) {
        Map<String, Object> r = refund(refundId);
        Row p = tx.execute(s -> {
            Row pay = store.lock((UUID) r.get("payment_id"));
            Map<String, Object> now = refund(refundId);
            if (!"REQUESTED".equals(now.get("status"))) throw new HandyFlowException("This refund was already decided", HttpStatus.CONFLICT, "ALREADY_DECIDED");
            boolean own = by.equals(now.get("requested_by"));
            if (approve && own && staff.peopleWhoMayApproveMoney() > 1) throw new HandyFlowException("Someone else must approve a refund you asked for", HttpStatus.FORBIDDEN, "SEGREGATION_OF_DUTIES");
            jdbc.update("UPDATE payment_refunds SET status = ?, decided_by = ?, decided_at = ?, self_approved = ? WHERE id = ?", approve ? "SENDING" : "REJECTED", by, store.now(), approve && own, refundId);
            staff.audit(by, byEmail, approve ? "APPROVE_REFUND" : "REJECT_REFUND", "PAYMENT", pay.id().toString(), pay.reference(), Map.of("amount", now.get("amount").toString(), "selfApproved", approve && own));
            return pay;
        });
        if (!approve) return "REJECTED";
        try {
            var o = provider().refund(new PaymentProvider.RefundRequest("hfr-" + refundId, p.reference(), (BigDecimal) r.get("amount"), p.currency(), "HandyFlow refund " + refundId));
            tx.executeWithoutResult(s -> { store.lock(p.id()); refundSettled(refundId, o.state(), o.providerRefundId(), o.failure()); });
        } catch (NoAnswer e) {
            tx.executeWithoutResult(s -> { store.lock(p.id()); refundUnknown(refundId, p); });
        }
        return (String) refund(refundId).get("status");
    }

    /** The refund may have gone out. It is never sent again by itself: that could pay the money back twice. */
    void refundUnknown(UUID refundId, Row p) {
        if (jdbc.update("UPDATE payment_refunds SET status = 'UNKNOWN' WHERE id = ? AND status = 'SENDING'", refundId) == 0) return;
        store.review("REFUND_NO_ANSWER", "The provider did not answer when payment " + p.reference() + " was refunded. Look on the provider's dashboard whether it went out", null, p.id(), p.tenantId());
    }

    /** The caller holds the lock on the payment. @return false when it contradicts what is known */
    boolean refundSettled(UUID refundId, RefundState state, String providerId, String failure) {
        Map<String, Object> r = refund(refundId);
        String was = (String) r.get("status");
        if (providerId != null) jdbc.update("UPDATE payment_refunds SET provider_refund_id = ? WHERE id = ?", providerId, refundId);
        if ("DONE".equals(was)) return state != RefundState.FAILED;
        if (state == RefundState.PENDING) {
            if (!"FAILED".equals(was)) jdbc.update("UPDATE payment_refunds SET status = 'PENDING' WHERE id = ?", refundId);
            return true;
        }
        UUID paymentId = (UUID) r.get("payment_id");
        if (state == RefundState.FAILED) {
            if ("FAILED".equals(was)) return true;
            jdbc.update("UPDATE payment_refunds SET status = 'FAILED', failure = ?, settled_at = ? WHERE id = ?", cut(failure == null ? "The provider could not refund it" : failure), store.now(), refundId);
            staff.tell("REFUND_FAILED", "A refund did not go through", "R" + r.get("amount") + ". " + (failure == null ? "" : failure), (UUID) r.get("tenant_id"));
            return true;
        }
        Row p = store.lock(paymentId);
        BigDecimal amount = (BigDecimal) r.get("amount");
        if (p.refunded().add(amount).compareTo(p.received()) > 0) return false;
        jdbc.update("UPDATE payment_refunds SET status = 'DONE', failure = NULL, settled_at = ? WHERE id = ?", store.now(), refundId);
        jdbc.update("UPDATE payment_transactions SET refunded_amount = refunded_amount + ? WHERE id = ?", amount, paymentId);
        PaymentOwner owner = owner(p.ownerKind());
        if (p.allocated() && owner != null) owner.refunded(new PaymentOwner.Refunded(p.tenantId(), p.ownerId(), p.id(), refundId, amount, (String) r.get("reason"), (UUID) r.get("requested_by"), (UUID) r.get("decided_by"), (Boolean) r.get("self_approved")));
        return true;
    }

    private Map<String, Object> refund(UUID id) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT * FROM payment_refunds WHERE id = ?", id);
        if (r.isEmpty()) throw PaymentStore.notFound();
        return r.get(0);
    }

    // ── Lists for staff ──────────────────────────────────────────────────────────

    @Override
    public List<Map<String, Object>> payments(UUID ownerId, int page, int size) {
        int n = Math.min(Math.max(size, 1), 200);
        String sql = """
            SELECT p.id, p.reference, p.tenant_id, t.name AS tenant_name, p.owner_kind, p.owner_id, p.kind, p.automatic, p.live, p.amount, p.currency, p.status, p.allocated, p.received_amount, p.refunded_amount, p.failure, p.created_at, p.settled_at
              FROM payment_transactions p JOIN tenants t ON t.id = p.tenant_id""" + (ownerId == null ? "" : " WHERE p.owner_id = ?") + " ORDER BY p.created_at DESC, p.id LIMIT " + n + " OFFSET " + Math.max(page, 0) * n;
        return ownerId == null ? jdbc.queryForList(sql) : jdbc.queryForList(sql, ownerId);
    }

    @Override
    public List<Refund> refunds(UUID tenantId) {
        return jdbc.query("""
            SELECT r.id, p.owner_id, r.amount, r.status, COALESCE(r.settled_at, r.decided_at) AS at FROM payment_refunds r JOIN payment_transactions p ON p.id = r.payment_id
             WHERE r.tenant_id = ? AND r.status IN ('SENDING', 'PENDING', 'UNKNOWN', 'DONE') ORDER BY 5 DESC LIMIT 200""",
                (rs, i) -> new Refund(rs.getObject("id", UUID.class), rs.getObject("owner_id", UUID.class), rs.getBigDecimal("amount"), "DONE".equals(rs.getString("status")), rs.getTimestamp("at").toInstant()), tenantId);
    }

    @Override
    public List<Map<String, Object>> refundsWaiting() {
        return jdbc.queryForList("""
            SELECT r.id, r.payment_id, p.reference, t.name AS tenant_name, r.amount, r.reason, r.status, r.requested_by, a.full_name AS requested_by_name, r.requested_at
              FROM payment_refunds r JOIN payment_transactions p ON p.id = r.payment_id JOIN tenants t ON t.id = r.tenant_id JOIN admin_users a ON a.id = r.requested_by
             WHERE r.status = 'REQUESTED' ORDER BY r.requested_at LIMIT 200""");
    }

    @Override
    public List<Map<String, Object>> reviews() {
        return jdbc.queryForList("""
            SELECT v.id, v.reason, v.detail, v.payment_id, v.event_id, p.reference, p.received_amount, p.refunded_amount, t.name AS tenant_name, e.event_type, e.redacted_body, v.created_at
              FROM payment_reviews v LEFT JOIN payment_transactions p ON p.id = v.payment_id LEFT JOIN payment_provider_events e ON e.id = v.event_id LEFT JOIN tenants t ON t.id = v.tenant_id
             WHERE v.status = 'OPEN' ORDER BY v.created_at LIMIT 200""");
    }

    @Override
    public void closeReview(UUID id, String note, UUID by, String byEmail) {
        if (note == null || note.strip().length() < 10) throw bad("Say what was done, in at least 10 characters", "NOTE_REQUIRED");
        if (note.replaceAll("[ -]", "").matches("(?s).*[0-9]{13}.*")) throw bad("Do not type card, account or ID numbers in the note", "NOTE_HAS_NUMBER");
        tx.executeWithoutResult(s -> {
            if (jdbc.update("UPDATE payment_reviews SET status = 'CLOSED', closed_by = ?, closed_at = ?, note = ? WHERE id = ? AND status = 'OPEN'", by, store.now(), cut(note.strip(), 500), id) == 0) throw PaymentStore.notFound();
            staff.audit(by, byEmail, "CLOSE_PAYMENT_REVIEW", "PAYMENT_REVIEW", id.toString(), null, null);
        });
    }

    // ── Helpers ──────────────────────────────────────────────────────────────────

    PaymentProvider provider() {
        return settings.provider().orElseThrow(() -> new HandyFlowException("Card payments are not switched on", HttpStatus.SERVICE_UNAVAILABLE, "PAYMENTS_OFF"));
    }

    private Row row(UUID tenant, String ownerKind, UUID ownerId, String kind, boolean automatic, PaymentProvider p, BigDecimal amount, UUID method, boolean save, String email, UUID by) {
        UUID id = UUID.randomUUID();
        return new Row(id, tenant, ownerKind, ownerId, kind, automatic, p.live(), "hf-" + id, amount.setScale(2, RoundingMode.HALF_UP), "ZAR", "CREATED", false, null, BigDecimal.ZERO, null, null, method, save, email, by, clock.instant());
    }

    private PaymentOwner owner(String kind) { return owners.stream().filter(o -> o.kind().equals(kind)).findFirst().orElse(null); }

    private static Payment payment(Row p) { return new Payment(p.id(), p.tenantId(), p.ownerId(), p.reference(), p.status(), p.failure(), p.actionUrl(), p.automatic(), p.createdAt()); }

    private LocalDate today() { return LocalDate.ofInstant(clock.instant(), BusinessTime.DEFAULT_ZONE); }

    private static String cut(String s) { return cut(s, 200); }

    private static String cut(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }

    private static HandyFlowException bad(String msg, String code) { return new HandyFlowException(msg, HttpStatus.BAD_REQUEST, code); }
}
