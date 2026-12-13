package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SoleUserRulesTest {
    @Test
    void onlyOtherPeopleCountAndNobodyTwice() {
        UUID me = UUID.randomUUID(), a = UUID.randomUUID(), b = UUID.randomUUID();
        assertEquals(0, SoleUserRules.otherApprovers(me, List.of(me)));
        assertEquals(1, SoleUserRules.otherApprovers(me, List.of(me, a, a)));
        assertEquals(2, SoleUserRules.otherApprovers(me, List.of(a, b, me)));
        assertEquals(0, SoleUserRules.otherApprovers(me, null));
    }

    @Test
    void refusalSaysHowManyAndWhatToDo() {
        assertTrue(SoleUserRules.refusal(1).contains("1 other person holds"));
        assertTrue(SoleUserRules.refusal(3).contains("3 other people hold"));
        assertTrue(SoleUserRules.refusal(1).contains("Approvals"));
    }
}
