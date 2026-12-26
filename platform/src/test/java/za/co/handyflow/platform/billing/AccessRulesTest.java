package za.co.handyflow.platform.billing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.billing.AccessRules.Action;
import za.co.handyflow.platform.billing.AccessRules.Verdict;
import za.co.handyflow.platform.shared.EntitlementSnapshot;
import za.co.handyflow.platform.shared.EntitlementState;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static za.co.handyflow.platform.billing.EntitlementSamples.*;

class AccessRulesTest {

    /** The table. A company that holds Fleet, with both rules switched on. */
    private static final String TABLE = """
            state             READ            WRITE           ALLOWED_WRITE   EXPORT
            TRIAL             ALLOW           ALLOW           ALLOW           ALLOW
            ACTIVE            ALLOW           ALLOW           ALLOW           ALLOW
            CHANGE_SCHEDULED  ALLOW           ALLOW           ALLOW           ALLOW
            PAST_DUE          ALLOW           ALLOW           ALLOW           ALLOW
            CANCELLING        ALLOW           ALLOW           ALLOW           ALLOW
            READ_ONLY         ALLOW           READ_ONLY       ALLOW           ALLOW
            RESTRICTED        RESTRICTED      RESTRICTED      RESTRICTED      ALLOW
            CLOSED            ACCOUNT_LOCKED  ACCOUNT_LOCKED  ACCOUNT_LOCKED  ACCOUNT_LOCKED
            """;

    @Test @DisplayName("State by action, for a held module, the free core it earns, and a shared service")
    void stateByAction() {
        Set<String> seen = new HashSet<>();
        String[] lines = TABLE.strip().split("\n");
        String[] head = lines[0].trim().split("\\s+");
        for (int i = 1; i < lines.length; i++) {
            String[] cell = lines[i].trim().split("\\s+");
            EntitlementSnapshot s = inState(EntitlementState.valueOf(cell[0]));
            seen.add(cell[0]);
            for (int c = 1; c < cell.length; c++) {
                for (String module : new String[] {"fleet", "crm", "approvals", "projects"}) {
                    assertEquals(Verdict.valueOf(cell[c]), AccessRules.decide(s, module, Action.valueOf(head[c]), ALL_ON), cell[0] + " " + head[c] + " " + module);
                }
            }
        }
        for (EntitlementState st : EntitlementState.values()) assertEquals(true, seen.contains(st.name()), st + " is missing from the table");
    }

    @Test @DisplayName("A module the company does not have is refused as not on the plan in every open state, for every action")
    void notHeld() {
        for (EntitlementState st : new EntitlementState[] {EntitlementState.TRIAL, EntitlementState.ACTIVE, EntitlementState.PAST_DUE, EntitlementState.CHANGE_SCHEDULED})
            for (Action a : Action.values())
                for (EntitlementSwitches on : new EntitlementSwitches[] {ALL_ON, ALL_OFF})
                    assertEquals(Verdict.NOT_ON_PLAN, AccessRules.decide(inState(st), "clinic", a, on), st + " " + a);
        assertEquals(Verdict.NOT_ON_PLAN, AccessRules.decide(inState(EntitlementState.CANCELLING), "clinic", Action.READ, ALL_ON));
        assertEquals(Verdict.NOT_ON_PLAN, AccessRules.decide(inState(EntitlementState.ACTIVE), " ", Action.READ, ALL_ON));
    }

    @Test @DisplayName("A module that ended while the account stays active: read-only, then export only")
    void endedModule() {
        EntitlementSnapshot s = company(active(), row("hr", "ACTIVE", 499), cancelledModule("fleet", -5), cancelledModule("fuel", -40));
        assertEquals(Verdict.READ_ONLY, AccessRules.decide(s, "fleet", Action.WRITE, ALL_ON));
        assertEquals(Verdict.ALLOW, AccessRules.decide(s, "fleet", Action.ALLOWED_WRITE, ALL_ON));
        assertEquals(Verdict.NOT_ON_PLAN, AccessRules.decide(s, "fuel", Action.READ, ALL_ON));
        assertEquals(Verdict.ALLOW, AccessRules.decide(s, "fuel", Action.EXPORT, ALL_ON));
        // until the stages are switched on, an ended module is simply off, as today
        assertEquals(Verdict.NOT_ON_PLAN, AccessRules.decide(s, "fleet", Action.READ, ALL_OFF));
    }

    @Test @DisplayName("Switched off, everything is as before: open or locked, and the free core follows the account")
    void switchesOff() {
        for (Action a : Action.values()) {
            assertEquals(Verdict.ALLOW, AccessRules.decide(inState(EntitlementState.PAST_DUE), "fleet", a, ALL_OFF));
            assertEquals(Verdict.ACCOUNT_LOCKED, AccessRules.decide(inState(EntitlementState.READ_ONLY), "fleet", a, ALL_OFF));
            assertEquals(Verdict.ACCOUNT_LOCKED, AccessRules.decide(inState(EntitlementState.READ_ONLY), "crm", a, ALL_OFF));
            assertEquals(Verdict.ALLOW, AccessRules.decide(inState(EntitlementState.READ_ONLY), "projects", a, ALL_OFF));
            assertEquals(Verdict.ALLOW, AccessRules.decide(company(active()), "crm", a, ALL_OFF));
            assertEquals(Verdict.NOT_ON_PLAN, AccessRules.decide(company(active()), "crm", a, new EntitlementSwitches(false, true)));
        }
    }
}
