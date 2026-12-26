package za.co.handyflow.platform.payments.domain;

import za.co.handyflow.platform.payments.PaymentProvider.Outcome;
import za.co.handyflow.platform.payments.PaymentProvider.State;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;

/**
 * What an answer of the provider does to a payment. Pure. The order in which answers arrive does not matter: a success is final, and a success after a
 * failure still counts.
 */
public final class PaymentRules {

    /** After this long without the provider knowing the payment, it never reached them. */
    public static final Duration NOT_FOUND_AFTER = Duration.ofMinutes(15);
    /** A payment page, or a confirmation with the bank, that nobody finished. */
    public static final Duration ABANDONED_AFTER = Duration.ofHours(24);

    public enum Step { NOTHING, PENDING, SUCCEED, FAIL, REVIEW }

    /** @param reason for REVIEW a code, for FAIL what the payer may read */
    public record Decision(Step step, String reason, String detail) {}

    /** What we asked for. @param metadata what we sent along */
    public record Expected(String status, BigDecimal amount, String currency, boolean live, Map<String, String> metadata, Duration age) {}

    private PaymentRules() {}

    public static boolean open(String status) { return "CREATED".equals(status) || "PENDING".equals(status) || "UNKNOWN".equals(status); }

    public static Decision decide(Expected e, Outcome o) {
        boolean settled = "SUCCEEDED".equals(e.status()) || "REVIEW".equals(e.status());
        switch (o.state()) {
            case SUCCEEDED -> {
                if (settled) return new Decision(Step.NOTHING, null, null);
                if (o.live() != e.live()) return new Decision(Step.REVIEW, "WRONG_MODE", "The provider answered in " + (o.live() ? "live" : "test") + " mode");
                for (Map.Entry<String, String> m : e.metadata().entrySet())
                    if (!m.getValue().equals(o.metadata().get(m.getKey()))) return new Decision(Step.REVIEW, "NOT_OURS", "The provider's " + m.getKey() + " is not the one we sent");
                if (o.amount() == null || o.amount().compareTo(e.amount()) != 0 || !e.currency().equals(o.currency()))
                    return new Decision(Step.REVIEW, "WRONG_AMOUNT", o.currency() + " " + o.amount() + " received, " + e.currency() + " " + e.amount() + " asked");
                return new Decision(Step.SUCCEED, null, null);
            }
            case FAILED -> {
                // A failure that arrives late never undoes a success.
                return open(e.status()) ? new Decision(Step.FAIL, o.failure() == null ? "The payment was declined" : o.failure(), null) : new Decision(Step.NOTHING, null, null);
            }
            case PENDING -> {
                if (!open(e.status())) return new Decision(Step.NOTHING, null, null);
                return e.age().compareTo(ABANDONED_AFTER) > 0 ? new Decision(Step.FAIL, "Not finished within 24 hours", null) : new Decision(Step.PENDING, null, null);
            }
            default -> {
                return open(e.status()) && e.age().compareTo(NOT_FOUND_AFTER) > 0 ? new Decision(Step.FAIL, "The payment did not reach the provider", null) : new Decision(Step.NOTHING, null, null);
            }
        }
    }
}
