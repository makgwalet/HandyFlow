package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.AuditPracticeRules;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuditPracticeRulesTest {

    @Test void namesAreRequiredAndLimited() {
        assertNotNull(AuditPracticeRules.nameProblem("client", " ", 200));
        assertNotNull(AuditPracticeRules.nameProblem("client", "x".repeat(201), 200));
        assertNull(AuditPracticeRules.nameProblem("client", "Acme (Pty) Ltd", 200));
    }

    @Test void rolesComeFromTheListOnly() {
        assertNull(AuditPracticeRules.roleProblem("ENGAGEMENT_PARTNER"));
        assertNotNull(AuditPracticeRules.roleProblem("CEO"));
        assertNotNull(AuditPracticeRules.roleProblem(null));
        assertEquals(16, AuditPracticeRules.ROLES.size());
    }

    @Test void entityTypes() {
        assertNull(AuditPracticeRules.entityTypeProblem("TRUST"));
        assertNotNull(AuditPracticeRules.entityTypeProblem("TRUSTEE"));
    }

    @Test void emailMayBeBlankButNotWrong() {
        assertNull(AuditPracticeRules.emailProblem(null));
        assertNull(AuditPracticeRules.emailProblem(" "));
        assertNull(AuditPracticeRules.emailProblem("a@firm.co.za"));
        assertNotNull(AuditPracticeRules.emailProblem("not-an-email"));
    }

    @Test void currencyIsAThreeLetterCode() {
        assertNull(AuditPracticeRules.currencyProblem("ZAR"));
        assertNotNull(AuditPracticeRules.currencyProblem("zar"));
        assertNotNull(AuditPracticeRules.currencyProblem("RAND"));
    }

    @Test void groupStructureCannotLoop() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), other = UUID.randomUUID();
        Map<UUID, UUID> parentOf = new HashMap<>();
        parentOf.put(a, null);   // a is the top
        parentOf.put(b, a);      // b under a
        parentOf.put(c, b);      // c under b
        assertNull(AuditPracticeRules.parentProblem(c, a, parentOf));            // move c up to a: fine
        assertNull(AuditPracticeRules.parentProblem(b, null, parentOf));         // make b a top entity: fine
        assertNotNull(AuditPracticeRules.parentProblem(a, c, parentOf));         // a under its own grandchild: loop
        assertNotNull(AuditPracticeRules.parentProblem(a, a, parentOf));         // own parent
        assertNotNull(AuditPracticeRules.parentProblem(c, other, parentOf));     // not an entity of this client
    }
}
