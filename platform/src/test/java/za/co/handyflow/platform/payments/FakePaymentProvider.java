package za.co.handyflow.platform.payments;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A provider for tests. It lives in the test sources on purpose: it can never be chosen on a real server. {@link #next} says what the next charge does; what
 * really happened to the money is in {@link #truth}, which only {@link #lookup} tells, as with a real provider.
 */
public class FakePaymentProvider implements PaymentProvider {

    public enum Next { PAY, DECLINE, TIMEOUT_BUT_PAID, TIMEOUT_NOT_PAID, WRONG_AMOUNT, CONFIRM }

    public static final Card CARD = new Card("AUTH_fake", "SIG_fake", "Visa", "4081");

    public final Deque<Next> next = new ArrayDeque<>();
    public final Map<String, Outcome> truth = new HashMap<>();
    public final List<ChargeRequest> charges = new ArrayList<>();
    public final List<RefundRequest> refunds = new ArrayList<>();
    public final Map<String, SessionRequest> sessions = new HashMap<>();
    /** While true nothing answers. */
    public boolean down;
    public RefundOutcome refundAnswer = new RefundOutcome(RefundState.PENDING, null, null);

    public void reset() { next.clear(); truth.clear(); charges.clear(); refunds.clear(); sessions.clear(); down = false; refundAnswer = new RefundOutcome(RefundState.PENDING, null, null); }

    @Override public String code() { return "FAKE"; }
    @Override public boolean configured() { return true; }
    @Override public boolean live() { return false; }

    @Override public Session createMethodSession(SessionRequest r) {
        answer();
        sessions.put(r.reference(), r);
        truth.put(r.reference(), Outcome.of(State.PENDING, null));
        return new Session("https://pay.example/" + r.reference());
    }

    /** The payer finishes the page. */
    public void payOnPage(String reference, boolean reusable) { SessionRequest r = sessions.get(reference); truth.put(reference, paid(r.amount(), r.metadata(), reusable ? CARD : null)); }

    @Override public Outcome charge(ChargeRequest r) {
        answer();
        charges.add(r);
        Next n = next.isEmpty() ? Next.PAY : next.poll();
        switch (n) {
            case DECLINE -> truth.put(r.reference(), Outcome.of(State.FAILED, "Insufficient Funds"));
            case WRONG_AMOUNT -> truth.put(r.reference(), paid(r.amount().subtract(BigDecimal.ONE), r.metadata(), null));
            case CONFIRM -> truth.put(r.reference(), new Outcome(State.PENDING, null, null, false, Map.of(), null, "https://bank.example/confirm", null));
            case TIMEOUT_NOT_PAID -> throw new NoAnswer("timeout");
            default -> truth.put(r.reference(), paid(r.amount(), r.metadata(), null));
        }
        if (n == Next.TIMEOUT_BUT_PAID) throw new NoAnswer("timeout");
        return truth.get(r.reference());
    }

    public static Outcome paid(BigDecimal amount, Map<String, String> metadata, Card card) { return new Outcome(State.SUCCEEDED, amount, "ZAR", false, metadata, null, null, card); }

    @Override public RefundOutcome refund(RefundRequest r) { answer(); refunds.add(r); return refundAnswer; }

    @Override public Outcome lookup(String reference) { answer(); return truth.getOrDefault(reference, Outcome.of(State.NOT_FOUND, null)); }

    /** The header "sig" must be "good". The body is "key|type|kind|reference|refund state|refund amount". */
    @Override public Event verifyEvent(Map<String, String> headers, byte[] body, Instant now) {
        if (!"good".equals(headers.get("sig"))) throw new NotGenuine("wrong signature");
        String[] f = new String(body).split("\\|", -1);
        EventKind k = EventKind.valueOf(f[2]);
        return new Event(f[0], f[1], k, f[3].isEmpty() ? null : f[3], false, k == EventKind.REFUND ? RefundState.valueOf(f[4]) : null, null, k == EventKind.REFUND ? new BigDecimal(f[5]) : null, "{}");
    }

    private void answer() { if (down) throw new NoAnswer("timeout"); }
}
