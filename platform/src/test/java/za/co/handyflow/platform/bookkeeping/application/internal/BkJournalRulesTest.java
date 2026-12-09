package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BkJournalRulesTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test void switchOffAllowsEverything() { assertNull(BkJournalRules.selfPostProblem(false, true, null)); }
    @Test void anotherPersonPostingNeedsNothing() { assertNull(BkJournalRules.selfPostProblem(true, false, null)); }
    @Test void preparerNeedsAReason() {
        assertNotNull(BkJournalRules.selfPostProblem(true, true, null));
        assertNotNull(BkJournalRules.selfPostProblem(true, true, "short"));
        assertNull(BkJournalRules.selfPostProblem(true, true, "Only person in the practice"));
    }
    @Test void selfMeansSamePersonAndKnownPreparer() {
        assertTrue(BkJournalRules.isSelf(A, A));
        assertFalse(BkJournalRules.isSelf(A, B));
        assertFalse(BkJournalRules.isSelf(null, null));
    }
}
