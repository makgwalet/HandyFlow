package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JournalEditRulesTest {

    @Test void aDraftAPersonMadeCanBeEdited() {
        assertNull(JournalInputRules.editProblem("DRAFT", null, null, "JE-1"));
        assertNull(JournalInputRules.editProblem("DRAFT", "  ", null, "JE-1"));
    }

    @Test void postedAndReversedJournalsCannot() {
        assertTrue(JournalInputRules.editProblem("POSTED", null, null, "JE-1").contains("reverse a posted journal"));
        assertTrue(JournalInputRules.editProblem("REVERSED", null, null, "JE-1").contains("reversed"));
    }

    @Test void aSystemDraftCannotBecauseItIsTheRecordOfABusinessEvent() {
        assertTrue(JournalInputRules.editProblem("DRAFT", "invoicing:invoice-issued:1", null, "JE-2").contains("made by the system"));
    }

    @Test void aDraftedReversalCannotBecauseItMustStayEqualAndOpposite() {
        assertTrue(JournalInputRules.editProblem("DRAFT", null, UUID.randomUUID(), "JE-3").contains("reversal"));
    }
}
