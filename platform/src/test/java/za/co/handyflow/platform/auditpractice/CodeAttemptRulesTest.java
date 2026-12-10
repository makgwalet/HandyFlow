package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.CodeAttemptRules;

import static org.junit.jupiter.api.Assertions.*;

class CodeAttemptRulesTest {
    @Test void blocksAtTheLimitNotBefore() {
        assertFalse(CodeAttemptRules.blocked(0));
        assertFalse(CodeAttemptRules.blocked(CodeAttemptRules.MAX_FAILURES - 1));
        assertTrue(CodeAttemptRules.blocked(CodeAttemptRules.MAX_FAILURES));
        assertTrue(CodeAttemptRules.blocked(CodeAttemptRules.MAX_FAILURES + 5));
    }
    @Test void theMessageSaysNothingAboutWhichCodesExist() {
        assertFalse(CodeAttemptRules.message().toLowerCase().contains("exist"));
    }
}
