package za.co.handyflow.platform.accountant.application.internal;

import za.co.handyflow.platform.accounting.application.PostingKeys;

import java.util.*;

/** Which fee notes have a ledger posting waiting in the failure queue, for the "not posted" flag. */
public final class PostingStatusRules {
    private PostingStatusRules() {}

    /** The queue's source keys; AccountantPostingService uses these same methods so the two cannot drift apart. */
    public static String writeOffKey(UUID feeNoteId) { return PostingKeys.of("accountant", "fee-note-write-off", feeNoteId); }
    public static String creditNoteKey(UUID creditNoteId) { return PostingKeys.of("accountant", "credit-note", creditNoteId); }
    public static String feeNoteKey(UUID feeNoteId) { return PostingKeys.of("accountant", "fee-note-issued", feeNoteId); }
    public static String paymentKey(UUID paymentId) { return PostingKeys.of("accountant", "payment-received", paymentId); }

    /**
     * A fee note is unposted when its own posting, or the posting of any payment received against it, is an open failure.
     *
     * @param feeNoteIds     the client's fee notes
     * @param paymentsByNote payment ids per fee note id
     * @param openKeys       source keys of open posting failures
     */
    public static Set<UUID> unposted(Collection<UUID> feeNoteIds, Map<UUID, List<UUID>> paymentsByNote, Set<String> openKeys) {
        Set<UUID> out = new LinkedHashSet<>();
        if (openKeys == null || openKeys.isEmpty()) return out;
        for (UUID id : feeNoteIds) {
            if (openKeys.contains(feeNoteKey(id))) { out.add(id); continue; }
            for (UUID p : paymentsByNote.getOrDefault(id, List.of()))
                if (openKeys.contains(paymentKey(p))) { out.add(id); break; }
        }
        return out;
    }
}
