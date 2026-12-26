package za.co.handyflow.platform.payments.paystack;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.payments.PaymentProvider.*;

import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** The adapter against a small local server that answers in the shapes of Paystack's documentation. No key is real. */
class PaystackProviderTest {

    static final String KEY = "sk_" + "test_" + "0123456789abcdef", SECRET = "whsec_" + "fake", OLD = "whsec_" + "older";
    static final Instant NOW = Instant.ofEpochSecond(1_800_000_000L);
    static final Map<String, String> META = Map.of("payment", "p1");

    HttpServer server;
    PaystackProvider paystack;
    final List<String> asked = new ArrayList<>();
    volatile int http = 200, delay = 0;
    volatile String answer = "{}";

    @BeforeEach void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", x -> {
            asked.add(x.getRequestMethod() + " " + x.getRequestURI() + " " + x.getRequestHeaders().getFirst("Authorization") + " " + new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            try { Thread.sleep(delay); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            byte[] b = answer.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(http, b.length);
            x.getResponseBody().write(b);
            x.close();
        });
        server.start();
        paystack = new PaystackProvider(KEY, SECRET + ", " + OLD, URI.create("http://127.0.0.1:" + server.getAddress().getPort()), Duration.ofMillis(700));
    }

    @AfterEach void stop() { server.stop(0); }

    private void says(int code, String body) { http = code; answer = body; }
    private Outcome charge() { return paystack.charge(new ChargeRequest("hf-1", new BigDecimal("155.80"), "ZAR", "a@b.co", "AUTH_x", META)); }

    @Test @DisplayName("Keys: test or live by the key itself; without a webhook secret it is not configured")
    void keys() {
        assertTrue(paystack.configured());
        assertFalse(paystack.live());
        assertTrue(new PaystackProvider("sk_" + "live_" + "0123456789", SECRET).live());
        for (String k : new String[]{"", "pk_" + "test_" + "0123456789", "whatever"}) assertFalse(new PaystackProvider(k, SECRET).configured());
        assertFalse(new PaystackProvider(KEY, " , ").configured());
    }

    @Test @DisplayName("A charge sends cents and our reference, and reads the answer")
    void charging() {
        says(200, "{\"status\":true,\"message\":\"Charge attempted\",\"data\":{\"amount\":15580,\"currency\":\"ZAR\",\"status\":\"success\",\"reference\":\"hf-1\",\"domain\":\"test\",\"metadata\":{\"payment\":\"p1\"},"
                + "\"authorization\":{\"authorization_code\":\"AUTH_y\",\"last4\":\"4081\",\"brand\":\"visa\",\"reusable\":true,\"signature\":\"SIG_1\",\"exp_year\":\"2030\"}}}");
        Outcome o = charge();
        assertEquals(State.SUCCEEDED, o.state());
        assertEquals(new BigDecimal("155.80"), o.amount());
        assertEquals("p1", o.metadata().get("payment"));
        assertEquals("4081", o.card().last4());
        assertEquals("Card[hidden]", o.card().toString());
        assertTrue(asked.get(0).startsWith("POST /transaction/charge_authorization Bearer " + KEY));
        assertTrue(asked.get(0).contains("\"amount\":\"15580\"") && asked.get(0).contains("\"reference\":\"hf-1\"") && asked.get(0).contains("\"authorization_code\":\"AUTH_x\""));
    }

    @Test @DisplayName("A declined card is an answer; a card that wants a confirmation is pending with its address")
    void declinedAndPaused() {
        says(200, "{\"status\":true,\"data\":{\"status\":\"failed\",\"gateway_response\":\"Insufficient Funds\",\"amount\":15580}}");
        assertEquals("Insufficient Funds", charge().failure());
        says(400, "{\"status\":false,\"message\":\"Invalid authorization code 4084084084084081\"}");
        assertEquals("Invalid authorization code [number]", charge().failure());
        says(200, "{\"status\":true,\"data\":{\"paused\":true,\"authorization_url\":\"https://checkout.paystack.com/x\",\"reference\":\"hf-1\"}}");
        assertEquals(State.PENDING, charge().state());
        assertEquals("https://checkout.paystack.com/x", charge().actionUrl());
    }

    @Test @DisplayName("A timeout, a server error, our own keys refused, a used reference and nonsense are never taken for a failed payment")
    void noAnswer() {
        delay = 1500;
        assertThrows(NoAnswer.class, this::charge);
        delay = 0;
        for (int code : new int[]{500, 502, 504, 401, 429}) { says(code, "{\"status\":false,\"message\":\"x\"}"); assertThrows(NoAnswer.class, this::charge); }
        says(400, "{\"status\":false,\"message\":\"Duplicate Transaction Reference\"}");
        assertThrows(NoAnswer.class, this::charge);
        says(200, "<html>");
        assertThrows(NoAnswer.class, this::charge);
        server.stop(0);
        assertThrows(NoAnswer.class, this::charge);
    }

    @Test @DisplayName("Looking a payment up: found, left open, unknown; metadata may come back as text")
    void lookup() {
        says(200, "{\"status\":true,\"data\":{\"status\":\"success\",\"amount\":100,\"currency\":\"ZAR\",\"domain\":\"live\",\"metadata\":\"{\\\"payment\\\":\\\"p1\\\"}\"}}");
        Outcome o = paystack.lookup("hf-1");
        assertTrue(o.live());
        assertEquals("p1", o.metadata().get("payment"));
        assertNull(o.card());
        assertTrue(asked.get(0).startsWith("GET /transaction/verify/hf-1 "));
        says(200, "{\"status\":true,\"data\":{\"status\":\"abandoned\"}}");
        assertEquals(State.PENDING, paystack.lookup("hf-1").state());
        says(400, "{\"status\":false,\"message\":\"Transaction reference not found\"}");
        assertEquals(State.NOT_FOUND, paystack.lookup("hf-1").state());
        says(404, "{\"status\":false,\"message\":\"x\"}");
        assertEquals(State.NOT_FOUND, paystack.lookup("hf-1").state());
    }

    @Test @DisplayName("The payment page takes cards only; a refund names the payment and our refund")
    void sessionAndRefund() {
        says(200, "{\"status\":true,\"data\":{\"authorization_url\":\"https://checkout.paystack.com/abc\"}}");
        assertEquals("https://checkout.paystack.com/abc", paystack.createMethodSession(new SessionRequest("hf-1", new BigDecimal("1.00"), "ZAR", "a@b.co", "https://app/billing", META)).url());
        assertTrue(asked.get(0).contains("\"channels\":[\"card\"]") && asked.get(0).contains("\"amount\":\"100\""));
        says(200, "{\"status\":true,\"data\":{\"id\":77,\"status\":\"pending\"}}");
        RefundOutcome r = paystack.refund(new RefundRequest("hfr-1", "hf-1", new BigDecimal("50.00"), "ZAR", "n"));
        assertEquals(RefundState.PENDING, r.state());
        assertEquals("77", r.providerRefundId());
        assertTrue(asked.get(1).contains("\"amount\":5000") && asked.get(1).contains("\"transaction\":\"hf-1\"") && asked.get(1).contains("\"reference\":\"hfr-1\""));
        says(400, "{\"status\":false,\"message\":\"Transaction has been fully reversed\"}");
        assertEquals(RefundState.FAILED, paystack.refund(new RefundRequest("hfr-2", "hf-1", new BigDecimal("50.00"), "ZAR", "n")).state());
    }

    // ── Notifications ────────────────────────────────────────────────────────────

    static final String PAID = "{\"event\":\"charge.success\",\"data\":{\"id\":59565,\"domain\":\"test\",\"status\":\"success\",\"reference\":\"hf-1\",\"amount\":15580,\"currency\":\"ZAR\",\"ip_address\":\"1.2.3.4\","
            + "\"metadata\":{\"company\":\"t1\"},\"customer\":{\"email\":\"ann@example.com\",\"first_name\":\"Ann\"},\"authorization\":{\"authorization_code\":\"AUTH_secret\",\"bin\":\"408408\",\"last4\":\"4081\",\"exp_month\":\"12\"}}}";

    private static Map<String, String> signed(String secret, String body, long at) { return Map.of("paystack-signature", "t=" + at + ",v1=whk_1:" + PaystackSignature.sign(secret, String.valueOf(at), body.getBytes(StandardCharsets.UTF_8))); }
    private Event read(Map<String, String> h, String body) { return paystack.verifyEvent(h, body.getBytes(StandardCharsets.UTF_8), NOW); }

    @Test @DisplayName("Genuine: either secret while one is replaced, within 5 minutes; the kept copy has no person, card, token or address in it")
    void genuine() {
        Event e = read(signed(SECRET, PAID, NOW.getEpochSecond() - 300), PAID);
        assertEquals("charge.success:59565", e.key());
        assertEquals(EventKind.PAYMENT, e.kind());
        assertEquals("hf-1", e.reference());
        assertFalse(e.live());
        for (String hidden : new String[]{"ann@", "Ann", "AUTH_secret", "408408", "4081", "1.2.3.4", "t1"}) assertFalse(e.redactedBody().contains(hidden), hidden);
        assertTrue(e.redactedBody().contains("\"authorization\":\"[removed]\"") && e.redactedBody().contains("15580"));
        assertEquals("charge.success:59565", read(signed(OLD, PAID, NOW.getEpochSecond()), PAID).key());
    }

    @Test @DisplayName("Refused: another secret, a changed body, an old or future time, no signature, the old header")
    void notGenuine() {
        long t = NOW.getEpochSecond();
        assertThrows(NotGenuine.class, () -> read(signed("whsec_" + "other", PAID, t), PAID));
        assertThrows(NotGenuine.class, () -> read(signed(SECRET, PAID, t), PAID.replace("15580", "15581")));
        assertThrows(NotGenuine.class, () -> read(signed(SECRET, PAID, t - 301), PAID));
        assertThrows(NotGenuine.class, () -> read(signed(SECRET, PAID, t + 301), PAID));
        assertThrows(NotGenuine.class, () -> read(Map.of(), PAID));
        assertThrows(NotGenuine.class, () -> read(Map.of("Paystack-Signature", "t=" + t), PAID));
        assertThrows(NotGenuine.class, () -> read(Map.of("X-Paystack-Signature", PaystackSignature.sign(SECRET, "", PAID.getBytes(StandardCharsets.UTF_8))), PAID));
        assertThrows(NotGenuine.class, () -> read(signed(SECRET, "[]", t), "[]"));
    }

    @Test @DisplayName("A refund notification without an id gets the hash of its body as key")
    void refundEvent() {
        String b = "{\"event\":\"refund.processed\",\"data\":{\"status\":\"processed\",\"transaction_reference\":\"hf-1\",\"refund_reference\":null,\"amount\":\"5000\",\"currency\":\"ZAR\",\"domain\":\"test\"}}";
        Event e = read(signed(SECRET, b, NOW.getEpochSecond()), b);
        assertEquals(RefundState.DONE, e.refund());
        assertEquals(new BigDecimal("50.00"), e.refundAmount());
        assertTrue(e.key().matches("refund\\.processed:[0-9a-f]{64}"));
        String d = "{\"event\":\"charge.dispute.create\",\"data\":{\"id\":5,\"transaction\":{\"reference\":\"hf-1\"}}}";
        assertEquals(EventKind.DISPUTE, read(signed(SECRET, d, NOW.getEpochSecond()), d).kind());
        assertEquals("hf-1", read(signed(SECRET, d, NOW.getEpochSecond()), d).reference());
    }
}
