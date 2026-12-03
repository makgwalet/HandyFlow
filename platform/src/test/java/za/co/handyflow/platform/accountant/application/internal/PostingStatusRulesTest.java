package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class PostingStatusRulesTest {
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), pay = UUID.randomUUID();

    @Test void nothingOpenMeansNothingFlagged() {
        assertTrue(PostingStatusRules.unposted(List.of(a, b), Map.of(), Set.of()).isEmpty());
    }

    @Test void feeNotePostingFailureFlagsThatNoteOnly() {
        Set<UUID> r = PostingStatusRules.unposted(List.of(a, b), Map.of(), Set.of(PostingStatusRules.feeNoteKey(a)));
        assertEquals(Set.of(a), r);
    }

    @Test void paymentPostingFailureFlagsItsFeeNote() {
        Set<UUID> r = PostingStatusRules.unposted(List.of(a, b), Map.of(b, List.of(pay)), Set.of(PostingStatusRules.paymentKey(pay)));
        assertEquals(Set.of(b), r);
    }

    @Test void failureForAnotherClientsNoteIsIgnored() {
        assertTrue(PostingStatusRules.unposted(List.of(a), Map.of(), Set.of(PostingStatusRules.feeNoteKey(UUID.randomUUID()))).isEmpty());
    }
}
