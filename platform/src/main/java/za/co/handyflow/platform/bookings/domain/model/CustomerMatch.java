package za.co.handyflow.platform.bookings.domain.model;

import java.util.List;
import java.util.UUID;

/**
 * Decides what an online booking does about the customer record, from the customers that share the visitor's email.
 * Never guesses: two possible customers means no link, and a blocked customer means no online booking at all.
 */
public final class CustomerMatch {
    private CustomerMatch() {}

    public record Candidate(UUID id, boolean blocked) {}
    public enum Kind { NONE, LINK, BLOCKED, AMBIGUOUS }
    public record Result(Kind kind, UUID customerId) {}

    public static Result decide(List<Candidate> sameEmail) {
        if (sameEmail == null || sameEmail.isEmpty()) return new Result(Kind.NONE, null);
        if (sameEmail.stream().anyMatch(Candidate::blocked)) return new Result(Kind.BLOCKED, null);
        if (sameEmail.size() > 1) return new Result(Kind.AMBIGUOUS, null);
        return new Result(Kind.LINK, sameEmail.get(0).id());
    }

    /** What the visitor is told. It does not say they are blocked. */
    public static final String REFUSAL = "We cannot take this booking online. Please contact the business directly.";
}
