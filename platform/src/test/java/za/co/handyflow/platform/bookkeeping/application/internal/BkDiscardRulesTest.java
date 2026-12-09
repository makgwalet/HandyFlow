package za.co.handyflow.platform.bookkeeping.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BkDiscardRulesTest {
    @Test void aDraftWithNoBankLinkCanGo() { assertNull(BkDiscardRules.problem("DRAFT", 0)); }
    @Test void aPostedJournalIsNeverDeleted() { assertTrue(BkDiscardRules.problem("POSTED", 0).contains("reversed instead")); }
    @Test void aMatchedBankLineBlocksIt() { assertTrue(BkDiscardRules.problem("DRAFT", 2).contains("Unmatch the bank line")); }
    @Test void postedWinsOverBankLine() { assertTrue(BkDiscardRules.problem("POSTED", 1).contains("Only a draft")); }
}
