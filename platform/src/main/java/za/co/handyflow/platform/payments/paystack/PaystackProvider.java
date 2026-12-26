package za.co.handyflow.platform.payments.paystack;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.payments.PaymentProvider;

import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Paystack (owner's choice of 26 December 2026). Written from its documentation as read that day; the pages are listed in docs/payments/PAYMENTS.md.
 *
 * Amounts are whole cents. A declined card is an answer (HTTP 200, or 400 with a message), a timeout or HTTP 5xx is not. Requests and answers are never logged.
 */
@Component
public class PaystackProvider implements PaymentProvider {

    private static final Pattern KEY = Pattern.compile("^(sk|rk)_(test|live)_[A-Za-z0-9]{10,}$");
    private static final Duration CONNECT = Duration.ofSeconds(5);

    private final String key;
    private final List<String> webhookSecrets;
    private final URI base;
    private final Duration timeout;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(CONNECT).followRedirects(HttpClient.Redirect.NEVER).build();
    private final ObjectMapper json = new ObjectMapper();

    @Autowired
    public PaystackProvider(@Value("${handyflow.payments.paystack.secret-key:}") String key, @Value("${handyflow.payments.paystack.webhook-secrets:}") String webhookSecrets) {
        this(key, webhookSecrets, URI.create("https://api.paystack.co"), Duration.ofSeconds(25));
    }

    PaystackProvider(String key, String webhookSecrets, URI base, Duration timeout) {
        this.key = key.strip();
        this.webhookSecrets = Arrays.stream(webhookSecrets.split(",")).map(String::strip).filter(s -> !s.isEmpty()).toList();
        this.base = base;
        this.timeout = timeout;
    }

    @Override public String code() { return "PAYSTACK"; }

    @Override public boolean configured() { return KEY.matcher(key).matches() && !webhookSecrets.isEmpty(); }

    @Override public boolean live() { return key.contains("_live_"); }

    @Override
    public Session createMethodSession(SessionRequest r) {
        ObjectNode b = body(r.reference(), r.amount(), r.currency(), r.email(), r.metadata());
        b.putArray("channels").add("card");   // only a card can be charged again
        b.put("callback_url", r.returnUrl());
        Answer a = call("POST", "/transaction/initialize", b);
        String url = text(a.data(), "authorization_url");
        if (!a.ok() || url == null || !url.startsWith("https://")) throw new NoAnswer("Paystack did not start the payment page (HTTP " + a.http() + ")");
        return new Session(url);
    }

    @Override
    public Outcome charge(ChargeRequest r) {
        ObjectNode b = body(r.reference(), r.amount(), r.currency(), r.email(), r.metadata());
        b.put("authorization_code", r.token());
        return outcome(call("POST", "/transaction/charge_authorization", b));
    }

    @Override
    public Outcome lookup(String reference) { return outcome(call("GET", "/transaction/verify/" + reference, null)); }

    @Override
    public RefundOutcome refund(RefundRequest r) {
        ObjectNode b = json.createObjectNode().put("transaction", r.paymentReference()).put("amount", cents(r.amount())).put("currency", r.currency()).put("reference", r.ownReference()).put("merchant_note", r.note());
        Answer a = call("POST", "/refund", b);
        if (!a.ok()) return new RefundOutcome(RefundState.FAILED, null, message(a));
        return new RefundOutcome(refundState(text(a.data(), "status")), text(a.data(), "id"), null);
    }

    @Override
    public Event verifyEvent(Map<String, String> headers, byte[] body, Instant now) {
        String header = headers.entrySet().stream().filter(h -> h.getKey().equalsIgnoreCase(PaystackSignature.HEADER)).map(Map.Entry::getValue).findFirst().orElse(null);
        String problem = PaystackSignature.problem(header, body, webhookSecrets, now.getEpochSecond());
        if (problem != null) throw new NotGenuine(problem);
        JsonNode root;
        try { root = json.readTree(body); } catch (IOException e) { throw new NotGenuine("not JSON"); }
        return PaystackEvents.read(root, body);
    }

    // ── Talking to Paystack ──────────────────────────────────────────────────────

    /** @param ok HTTP 2xx and "status": true, which only means that the request was understood; the payment's own state is in data */
    private record Answer(int http, boolean ok, String message, JsonNode data) {}

    private Answer call(String method, String path, ObjectNode body) {
        HttpRequest.Builder q = HttpRequest.newBuilder(base.resolve(path)).timeout(timeout).header("Authorization", "Bearer " + key).header("Accept", "application/json");
        if (body == null) q.GET();
        else q.header("Content-Type", "application/json").method(method, HttpRequest.BodyPublishers.ofString(body.toString(), StandardCharsets.UTF_8));
        HttpResponse<String> r;
        try {
            r = http.send(q.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new NoAnswer("Paystack did not answer (" + e.getClass().getSimpleName() + ")");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new NoAnswer("Interrupted while waiting for Paystack");
        }
        // 401 and 403 are our own keys, 429 is too many calls: none of them says anything about the payment.
        if (r.statusCode() >= 500 || r.statusCode() == 401 || r.statusCode() == 403 || r.statusCode() == 429) throw new NoAnswer("Paystack answered HTTP " + r.statusCode());
        try {
            JsonNode n = json.readTree(r.body());
            return new Answer(r.statusCode(), r.statusCode() / 100 == 2 && n.path("status").asBoolean(false), text(n, "message"), n.path("data"));
        } catch (IOException e) {
            throw new NoAnswer("Paystack's answer could not be read (HTTP " + r.statusCode() + ")");
        }
    }

    private static Outcome outcome(Answer a) {
        String said = a.message() == null ? "" : a.message().toLowerCase(Locale.ROOT);
        if (a.http() == 404 || (!a.ok() && said.contains("reference not found"))) return Outcome.of(State.NOT_FOUND, null);
        // The reference was used before: this answer is about the request, not the payment. A lookup tells.
        if (!a.ok() && said.contains("duplicate")) throw new NoAnswer("Paystack already has this reference");
        if (!a.ok()) return Outcome.of(State.FAILED, message(a));
        JsonNode d = a.data();
        String url = text(d, "authorization_url");
        if (d.path("paused").asBoolean(false)) return new Outcome(State.PENDING, null, null, false, Map.of(), null, url != null && url.startsWith("https://") ? url : null, null);
        State state = switch (String.valueOf(text(d, "status"))) {
            case "success" -> State.SUCCEEDED;
            case "failed", "reversed" -> State.FAILED;
            default -> State.PENDING;   // pending, processing, ongoing, queued, abandoned (the page is open or was left)
        };
        JsonNode auth = d.path("authorization");
        String token = text(auth, "authorization_code"), print = text(auth, "signature"), last4 = text(auth, "last4");
        Card card = auth.path("reusable").asBoolean(false) && token != null ? new Card(token, print == null ? token : print, text(auth, "brand"), last4 != null && last4.matches("[0-9]{4}") ? last4 : null) : null;
        String failure = state == State.FAILED ? first(text(d, "gateway_response"), text(d, "message")) : null;
        return new Outcome(state, rand(d.path("amount")), text(d, "currency"), "live".equals(text(d, "domain")), metadata(d.path("metadata")), failure, null, card);
    }

    private ObjectNode body(String reference, BigDecimal amount, String currency, String email, Map<String, String> metadata) {
        ObjectNode b = json.createObjectNode().put("reference", reference).put("amount", String.valueOf(cents(amount))).put("currency", currency).put("email", email);
        ObjectNode m = json.createObjectNode();
        metadata.forEach(m::put);
        return b.put("metadata", m.toString());
    }

    /** Sent as text; comes back as text or as an object. */
    private static Map<String, String> metadata(JsonNode n) {
        JsonNode o = n;
        if (n.isTextual() && n.asText().startsWith("{")) {
            try { o = new ObjectMapper().readTree(n.asText()); } catch (IOException e) { return Map.of(); }
        }
        Map<String, String> m = new LinkedHashMap<>();
        if (o.isObject()) o.fields().forEachRemaining(f -> { if (f.getValue().isValueNode()) m.put(f.getKey(), f.getValue().asText()); });
        return m;
    }

    static RefundState refundState(String status) {
        return switch (String.valueOf(status)) {
            case "processed" -> RefundState.DONE;
            case "failed" -> RefundState.FAILED;
            default -> RefundState.PENDING;
        };
    }

    static long cents(BigDecimal rand) { return rand.setScale(2, RoundingMode.UNNECESSARY).movePointRight(2).longValueExact(); }

    /** Cents, as a number or as text, in rand; null when it is neither. */
    static BigDecimal rand(JsonNode cents) {
        String s = cents.isValueNode() ? cents.asText() : "";
        return s.matches("[0-9]{1,12}") ? new BigDecimal(s).movePointLeft(2).setScale(2, RoundingMode.UNNECESSARY) : null;
    }

    static String text(JsonNode n, String field) {
        JsonNode v = n == null ? null : n.get(field);
        return v == null || v.isNull() || !v.isValueNode() || v.asText().isBlank() ? null : v.asText();
    }

    private static String message(Answer a) { return first(a.message(), "HTTP " + a.http()); }

    private static String first(String a, String b) {
        String s = a != null ? a : b;
        return s == null ? null : s.replaceAll("[0-9]{6,}", "[number]").substring(0, Math.min(200, s.replaceAll("[0-9]{6,}", "[number]").length()));
    }
}
