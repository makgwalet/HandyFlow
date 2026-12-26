package za.co.handyflow.platform.billing.invoicing;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.billing.invoicing.InvoiceEngine.Actor;
import za.co.handyflow.platform.payments.FakePaymentProvider;
import za.co.handyflow.platform.payments.FakePaymentProvider.Next;
import za.co.handyflow.platform.payments.PaymentProvider.RefundOutcome;
import za.co.handyflow.platform.payments.PaymentProvider.RefundState;
import za.co.handyflow.platform.payments.Payments;
import za.co.handyflow.platform.payments.application.internal.PaymentEvents;
import za.co.handyflow.platform.payments.application.internal.PaymentEvents.Result;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

/** Card payments for a HandyFlow invoice against a real database, with a fake provider. Needs Docker; skipped, not failed, without it. See docs/payments/PAYMENTS.md. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class CardPaymentsIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void settings(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
        r.add("handyflow.payments.provider", () -> "FAKE");
    }

    static class TestClock extends Clock {
        volatile Instant now = Instant.parse("2027-02-01T04:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId z) { return this; }
        @Override public Instant instant() { return now; }
        void to(String local) { now = LocalDateTime.parse(local).atZone(ZoneId.of("Africa/Johannesburg")).toInstant(); }
        void later(int minutes) { now = now.plusSeconds(60L * minutes); }
    }

    @TestConfiguration
    static class Fakes {
        @Bean @Primary TestClock testClock() { return new TestClock(); }
        @Bean FakePaymentProvider fakePaymentProvider() { return new FakePaymentProvider(); }
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired TestClock clock;
    @Autowired FakePaymentProvider bank;
    @Autowired InvoiceEngine engine;
    @Autowired SubscriptionInvoices invoices;
    @Autowired CardCollection collection;
    @Autowired Payments payments;
    @Autowired PaymentEvents events;

    final UUID id = UUID.randomUUID(), user = UUID.randomUUID();
    Actor ann, ben;
    UUID invoice;

    @BeforeEach void aCompanyWithASentInvoiceAndACard() {
        bank.reset();
        clock.to("2027-02-01T06:00");
        jdbc.update("UPDATE admin_users SET active = FALSE");
        ann = person("ann");
        ben = person("ben");
        jdbc.update("UPDATE billing_invoices SET status = 'VOID' WHERE status = 'SENT'");
        jdbc.update("UPDATE payment_transactions SET status = 'FAILED' WHERE status IN ('CREATED', 'PENDING', 'UNKNOWN')");
        jdbc.update("UPDATE payment_reviews SET status = 'CLOSED'");
        jdbc.update("DELETE FROM admin_notifications");
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Zeta', ?, ?, 'ACTIVE')", id, id, "c" + id.toString().substring(0, 8), id + "@example.com");
        jdbc.update("INSERT INTO subscriptions (tenant_id, plan_id, status, current_period_end) SELECT ?, id, 'ACTIVE', NOW() + interval '30 days' FROM plans WHERE name = 'ESSENTIAL'", id);
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, activated_at) VALUES (?, 'fleet', 'ACTIVE', TIMESTAMP '2026-11-10 08:00')", id);
        invoice = engine.monthly(id, YearMonth.of(2027, 2), ann).id();   // R299.00 + VAT = R343.85
        invoices.send(invoice, ann);                                    // due 3 March 2027
        saveCard();
    }

    private Actor person(String name) {
        UUID p = UUID.randomUUID();
        jdbc.update("INSERT INTO admin_users (id, email, password_hash, full_name, role, active) VALUES (?, ?, '!', ?, 'FINANCE', TRUE)", p, name + p + "@handyflow.co.za", name);
        return new Actor(p, name + p + "@handyflow.co.za");
    }

    private void saveCard() {
        Payments.Session s = collection.session(id, null, true, user);
        bank.payOnPage(s.reference(), true);
        payments.check(id, s.reference());
    }

    private Result event(String key, String type, String kind, String reference, String refund, String amount) {
        return events.receive("fake", Map.of("sig", "good"), String.join("|", key, type, kind, reference, refund, amount).getBytes());
    }
    private Result paidEvent(String reference) { return event("ok:" + reference, "charge.success", "PAYMENT", reference, "", ""); }

    private Object inv(String field) { return invoices.get(invoice).get(field); }
    private List<String> reviews() { return jdbc.queryForList("SELECT reason FROM payment_reviews WHERE status = 'OPEN' AND (tenant_id = ? OR tenant_id IS NULL) ORDER BY created_at", String.class, id); }
    private String status(String reference) { return jdbc.queryForObject("SELECT status FROM payment_transactions WHERE reference = ?", String.class, reference); }
    private UUID payment(String reference) { return jdbc.queryForObject("SELECT id FROM payment_transactions WHERE reference = ?", UUID.class, reference); }
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static String code(Runnable r) { return assertThrows(HandyFlowException.class, r::run).getErrorCode(); }

    // ── Saving a card and paying ─────────────────────────────────────────────────

    @Test @DisplayName("A saved card is a sealed token with brand and last four digits, saved with consent; the R1.00 check waits for a refund approval")
    void savedCard() {
        assertEquals("visa", payments.method(id).brand());
        assertEquals("4081", payments.method(id).last4());
        Map<String, Object> row = jdbc.queryForMap("SELECT * FROM payment_methods WHERE tenant_id = ?", id);
        assertFalse(row.toString().contains("AUTH_fake"));
        assertFalse(row.toString().contains("SIG_fake"));
        assertEquals(user, row.get("consent_by"));
        Map<String, Object> refund = payments.refundsWaiting().stream().filter(r -> d("1.00").equals(r.get("amount")) && "Zeta".equals(r.get("tenant_name"))).reduce((a, b) -> b).orElseThrow();
        assertEquals(PlatformStaffFacade.SYSTEM_ID, refund.get("requested_by"));
        assertEquals("CONSENT_REQUIRED", code(() -> collection.session(id, null, false, user)));
        assertEquals("NOT_FOUND", code(() -> payments.removeMethod(UUID.randomUUID(), payments.method(id).id(), user)));
        payments.removeMethod(id, payments.method(id).id(), user);
        assertNull(payments.method(id));
        assertEquals("NO_PAYMENT_METHOD", code(() -> collection.charge(invoice, ann)));
    }

    @Test @DisplayName("Coming back in the browser pays nothing by itself; only the provider's own record does")
    void theBrowserIsNotTrusted() {
        Payments.Session s = collection.session(id, invoice, false, user);
        assertTrue(bank.sessions.get(s.reference()).returnUrl().endsWith("/billing?payment=" + s.reference()));
        assertEquals("PENDING", payments.check(id, s.reference()).status());
        assertEquals("SENT", inv("status"));
        assertEquals("NOT_FOUND", code(() -> payments.check(UUID.randomUUID(), s.reference())));
        bank.payOnPage(s.reference(), false);
        assertEquals("SUCCEEDED", payments.check(id, s.reference()).status());
        assertEquals("PAID", inv("status"));
        assertEquals("NOT_FOUND", code(() -> collection.session(UUID.randomUUID(), invoice, false, user)));
        assertEquals("ALREADY_PAID", code(() -> collection.session(id, invoice, false, user)));
    }

    @Test @DisplayName("Staff press Charge: the balance is charged once, with company and invoice sent along")
    void charge() {
        Payments.Payment p = collection.charge(invoice, ann);
        assertEquals("SUCCEEDED", p.status());
        assertEquals("PAID", inv("status"));
        assertEquals(d("343.85"), bank.charges.get(0).amount());
        assertEquals("SUBSCRIPTION_INVOICE:" + invoice, bank.charges.get(0).metadata().get("for"));
        assertEquals(id.toString(), bank.charges.get(0).metadata().get("company"));
        assertEquals("INVOICE_NOT_SENT", code(() -> collection.charge(invoice, ann)));
        assertEquals(1, bank.charges.size());
    }

    // ── Notifications ────────────────────────────────────────────────────────────

    @Test @DisplayName("A bad signature is refused and nothing is stored; another provider's address is off")
    void badSignature() {
        int before = jdbc.queryForObject("SELECT count(*) FROM payment_provider_events", Integer.class);
        assertEquals(Result.NOT_GENUINE, events.receive("fake", Map.of("sig", "bad"), ("x|charge.success|PAYMENT|hf-x||").getBytes()));
        assertEquals(Result.OFF, events.receive("paystack", Map.of("sig", "good"), "x".getBytes()));
        assertEquals(before, jdbc.queryForObject("SELECT count(*) FROM payment_provider_events", Integer.class).intValue());
    }

    @Test @DisplayName("The same notification five times, also at once, pays once")
    void duplicate() throws Exception {
        Payments.Session s = collection.session(id, invoice, false, user);
        bank.payOnPage(s.reference(), false);
        CountDownLatch go = new CountDownLatch(1);
        List<Result> got = new ArrayList<>();
        try (var pool = Executors.newFixedThreadPool(5)) {
            List<Future<Result>> all = new ArrayList<>();
            for (int i = 0; i < 5; i++) all.add(pool.submit(() -> { go.await(); return paidEvent(s.reference()); }));
            go.countDown();
            for (var f : all) got.add(f.get());
        }
        assertEquals(1L, got.stream().filter(r -> r == Result.STORED).count());
        assertEquals("PAID", inv("status"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM billing_payments WHERE invoice_id = ?", Integer.class, invoice));
        assertEquals(4, jdbc.queryForObject("SELECT repeats FROM payment_provider_events WHERE event_key = ?", Integer.class, "ok:" + s.reference()));
        assertEquals(List.of(), reviews());
    }

    @Test @DisplayName("A wrong amount is not put against the invoice; a person decides and can refund it")
    void wrongAmount() {
        bank.next.add(Next.WRONG_AMOUNT);
        Payments.Payment p = collection.charge(invoice, ann);
        assertEquals("REVIEW", p.status());
        assertEquals("SENT", inv("status"));
        assertEquals(d("343.85"), inv("balance"));
        assertEquals(List.of("WRONG_AMOUNT"), reviews());
        paidEvent(p.reference());
        assertEquals(List.of("WRONG_AMOUNT"), reviews());
        UUID r = payments.requestRefund(p.id(), null, "Wrong amount was charged", ann.id(), ann.email());
        bank.refundAnswer = new RefundOutcome(RefundState.DONE, "77", null);
        assertEquals("DONE", payments.decideRefund(r, true, ben.id(), ben.email()));
        assertEquals(d("342.85"), bank.refunds.get(0).amount());
        assertEquals(d("0.00"), inv("amount_credited"));   // it never paid the invoice, so there is nothing to credit
    }

    @Test @DisplayName("A payment that failed and then turns out to be paid still pays the invoice; a failure after that changes nothing")
    void lateSuccessAfterFailure() {
        bank.next.add(Next.DECLINE);
        Payments.Payment p = collection.charge(invoice, ann);
        assertEquals("FAILED", p.status());
        assertEquals("Insufficient Funds", p.failure());
        bank.truth.put(p.reference(), FakePaymentProvider.paid(d("343.85"), bank.charges.get(0).metadata(), null));
        assertEquals(Result.STORED, paidEvent(p.reference()));
        assertEquals("SUCCEEDED", status(p.reference()));
        assertEquals("PAID", inv("status"));
        bank.truth.put(p.reference(), za.co.handyflow.platform.payments.PaymentProvider.Outcome.of(za.co.handyflow.platform.payments.PaymentProvider.State.FAILED, "x"));
        payments.check(id, p.reference());
        assertEquals("SUCCEEDED", status(p.reference()));
    }

    @Test @DisplayName("Unknown references, disputes and money for a paid invoice go to the review list; closing one needs a note")
    void toReview() {
        event("u1", "charge.success", "PAYMENT", "someone-else", "", "");
        event("o1", "subscription.create", "OTHER", "", "", "");
        Payments.Session s = collection.session(id, invoice, false, user);
        invoices.markPaid(invoice, ann);                       // paid by EFT in the meantime
        bank.payOnPage(s.reference(), false);
        paidEvent(s.reference());
        event("d1", "charge.dispute.create", "DISPUTE", s.reference(), "", "");
        assertEquals(List.of("UNMATCHED", "NOT_ALLOCATED", "DISPUTE"), reviews().stream().sorted(java.util.Comparator.comparing(List.of("UNMATCHED", "NOT_ALLOCATED", "DISPUTE")::indexOf)).toList());
        UUID first = (UUID) payments.reviews().get(0).get("id");
        assertEquals("NOTE_REQUIRED", code(() -> payments.closeReview(first, "ok", ann.id(), ann.email())));
        assertEquals("NOTE_HAS_NUMBER", code(() -> payments.closeReview(first, "card 4084 0840 8408 4081", ann.id(), ann.email())));
        payments.closeReview(first, "Asked the provider about it", ann.id(), ann.email());
        assertEquals(2, reviews().size());
    }

    // ── No answer ────────────────────────────────────────────────────────────────

    @Test @DisplayName("The provider times out after charging: nothing is charged again, and the next look finds the payment")
    void timeoutButPaid() {
        bank.next.add(Next.TIMEOUT_BUT_PAID);
        Payments.Payment p = collection.charge(invoice, ann);
        assertEquals("UNKNOWN", p.status());
        assertEquals("SENT", inv("status"));
        assertEquals("CHARGE_IN_PROGRESS", code(() -> collection.charge(invoice, ann)));
        clock.later(5);
        bank.down = true;
        events.sweep();
        assertEquals("UNKNOWN", status(p.reference()));
        bank.down = false;
        clock.later(5);
        events.sweep();
        assertEquals("PAID", inv("status"));
        assertEquals(1, bank.charges.size());
    }

    @Test @DisplayName("The provider times out and never got it: failed after 15 minutes, and then it may be charged again")
    void timeoutNotPaid() {
        bank.next.add(Next.TIMEOUT_NOT_PAID);
        Payments.Payment p = collection.charge(invoice, ann);
        clock.later(10);
        events.sweep();
        assertEquals("UNKNOWN", status(p.reference()));
        clock.later(10);
        events.sweep();
        assertEquals("FAILED", status(p.reference()));
        assertEquals("SUCCEEDED", collection.charge(invoice, ann).status());
    }

    @Test @DisplayName("A notification while the provider's own lookup is down is kept and handled later")
    void eventBeforeTheAnswer() {
        Payments.Session s = collection.session(id, invoice, false, user);
        bank.payOnPage(s.reference(), false);
        bank.down = true;
        assertEquals(Result.STORED, paidEvent(s.reference()));
        assertEquals("SENT", inv("status"));
        bank.down = false;
        clock.later(10);
        events.sweep();
        assertEquals("PAID", inv("status"));
        assertEquals("DONE", jdbc.queryForObject("SELECT handling FROM payment_provider_events WHERE event_key = ?", String.class, "ok:" + s.reference()));
    }

    // ── Refunds ──────────────────────────────────────────────────────────────────

    @Test @DisplayName("A refund needs a second person, leaves once, makes a credit note and owes nothing again; notifications may come in any order")
    void refund() {
        UUID pay = collection.charge(invoice, ann).id();
        String ref = bank.charges.get(0).reference();
        assertEquals("AMOUNT_TOO_HIGH", code(() -> payments.requestRefund(pay, d("343.86"), "Charged by mistake", ann.id(), ann.email())));
        UUID r = payments.requestRefund(pay, d("115.00"), "Charged by mistake", ann.id(), ann.email());
        assertEquals("AMOUNT_TOO_HIGH", code(() -> payments.requestRefund(pay, d("228.86"), "Charged by mistake", ann.id(), ann.email())));
        assertEquals("SEGREGATION_OF_DUTIES", code(() -> payments.decideRefund(r, true, ann.id(), ann.email())));
        assertEquals(0, bank.refunds.size());
        assertEquals("PENDING", payments.decideRefund(r, true, ben.id(), ben.email()));
        assertEquals("ALREADY_DECIDED", code(() -> payments.decideRefund(r, true, ben.id(), ben.email())));
        assertEquals(1, bank.refunds.size());
        event("r2" + r, "refund.processed", "REFUND", ref, "DONE", "115.00");
        event("r1" + r, "refund.pending", "REFUND", ref, "PENDING", "115.00");     // late
        event("r3" + r, "refund.processed", "REFUND", ref, "DONE", "115.00");      // again, under another key
        assertEquals("DONE", jdbc.queryForObject("SELECT status FROM payment_refunds WHERE id = ?", String.class, r));
        assertEquals("PAID", inv("status"));
        assertEquals(d("228.85"), inv("amount_paid"));
        assertEquals(d("115.00"), inv("amount_credited"));
        assertEquals(d("0.00"), inv("balance"));
        Map<String, Object> note = jdbc.queryForMap("SELECT subtotal, vat_amount, requested_by, decided_by, self_approved FROM billing_credit_notes WHERE invoice_id = ?", invoice);
        assertEquals(d("100.00"), note.get("subtotal"));
        assertEquals(d("15.00"), note.get("vat_amount"));
        assertEquals(ben.id(), note.get("decided_by"));
        assertEquals(List.of(), reviews());
        event("r4" + r, "refund.failed", "REFUND", ref, "FAILED", "115.00");
        event("r5" + r, "refund.processed", "REFUND", ref, "DONE", "9.00");
        assertEquals(2, reviews().size());
        assertTrue(reviews().containsAll(List.of("CONTRADICTION", "REFUND_NOT_OURS")));
    }

    @Test @DisplayName("With one person who may approve money, that person may approve the refund, and it is recorded")
    void soleOperator() {
        UUID pay = collection.charge(invoice, ann).id();
        jdbc.update("UPDATE admin_users SET active = FALSE WHERE id = ?", ben.id());
        bank.refundAnswer = new RefundOutcome(RefundState.DONE, "9", null);
        UUID r = payments.requestRefund(pay, null, "Charged by mistake", ann.id(), ann.email());
        assertEquals("DONE", payments.decideRefund(r, true, ann.id(), ann.email()));
        assertEquals(true, jdbc.queryForObject("SELECT self_approved FROM payment_refunds WHERE id = ?", Boolean.class, r));
        assertEquals("CREDITED", inv("status"));
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM admin_audit_log WHERE action = 'APPROVE_REFUND' AND admin_user_id = ? AND details ->> 'selfApproved' = 'true'", Integer.class, ann.id()));
    }

    @Test @DisplayName("A refund without an answer is never sent again by itself; a person is told, and the notification settles it")
    void refundTimeout() {
        UUID pay = collection.charge(invoice, ann).id();
        UUID r = payments.requestRefund(pay, null, "Charged by mistake", ann.id(), ann.email());
        bank.down = true;
        assertEquals("UNKNOWN", payments.decideRefund(r, true, ben.id(), ben.email()));
        bank.down = false;
        assertEquals(List.of("REFUND_NO_ANSWER"), reviews());
        clock.later(60);
        events.sweep();
        assertEquals(0, bank.refunds.size());
        event("rx" + r, "refund.processed", "REFUND", bank.charges.get(0).reference(), "DONE", "343.85");
        assertEquals("CREDITED", inv("status"));
    }

    // ── Retries ──────────────────────────────────────────────────────────────────

    @Test @DisplayName("Charged on the due date and 1, 3 and 5 days after it failed, once a day, with a message each time; then it stops")
    void retries() {
        for (int i = 0; i < 4; i++) bank.next.add(Next.DECLINE);
        List<String> days = new ArrayList<>();
        for (int day = 1; day <= 20; day++) {
            clock.to(String.format("2027-03-%02dT07:00", day));
            int before = bank.charges.size();
            collection.run();
            collection.run();
            if (bank.charges.size() > before) days.add(day + "x" + (bank.charges.size() - before));
        }
        assertEquals(List.of("3x1", "4x1", "6x1", "8x1"), days);
        assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM admin_notifications WHERE type = 'CARD_COLLECTION_ENDED'", Integer.class));
        assertEquals("SENT", inv("status"));
    }

    @Test @DisplayName("A retry that works pays the invoice, ends the overdue process and stops the retries")
    void retryWorks() {
        bank.next.add(Next.DECLINE);
        clock.to("2027-03-03T07:00");
        assertEquals(1, collection.run().failed());
        jdbc.update("UPDATE subscriptions SET status = 'PAST_DUE', past_due_since = ? WHERE tenant_id = ?", java.sql.Timestamp.from(clock.now), id);
        clock.to("2027-03-04T07:00");
        assertEquals(1, collection.run().charged());
        assertEquals("PAID", inv("status"));
        assertEquals("ACTIVE", jdbc.queryForObject("SELECT status FROM subscriptions WHERE tenant_id = ?", String.class, id));
        clock.to("2027-03-06T07:00");
        assertEquals(0, collection.run().charged());
        assertEquals(2, bank.charges.size());
    }

    @Test @DisplayName("When the bank wants a confirmation nothing is charged again that day, and what nobody confirms fails after 24 hours")
    void confirm() {
        bank.next.add(Next.CONFIRM);
        clock.to("2027-03-03T07:00");
        assertEquals(1, collection.run().noAnswerYet());
        assertEquals(1, collection.run().noAnswerYet());
        assertEquals(1, bank.charges.size());
        clock.to("2027-03-04T08:00");
        events.sweep();
        assertEquals("FAILED", status(bank.charges.get(0).reference()));
    }
}
