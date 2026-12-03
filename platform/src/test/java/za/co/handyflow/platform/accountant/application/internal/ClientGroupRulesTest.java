package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ClientGroupRulesTest {
    @Test void aNameIsRequired() {
        assertNotNull(ClientGroupRules.nameProblem(null, List.of()));
        assertNotNull(ClientGroupRules.nameProblem("   ", List.of()));
        assertNull(ClientGroupRules.nameProblem("Dlamini family", List.of()));
    }

    @Test void aNameCannotRepeatAnotherGroupIgnoringCase() {
        assertNotNull(ClientGroupRules.nameProblem("dlamini FAMILY ", List.of("Dlamini family")));
        assertNull(ClientGroupRules.nameProblem("Dlamini family", List.of("Naidoo family")));
    }

    @Test void nameAndNotesHaveLengthLimits() {
        assertNotNull(ClientGroupRules.nameProblem("x".repeat(121), List.of()));
        assertNull(ClientGroupRules.nameProblem("x".repeat(120), List.of()));
        assertNotNull(ClientGroupRules.notesProblem("x".repeat(501)));
        assertNull(ClientGroupRules.notesProblem(null));
    }

    @Test void onlyAnEmptyGroupCanBeDeleted() {
        assertNull(ClientGroupRules.deleteProblem(0));
        assertTrue(ClientGroupRules.deleteProblem(1).contains("1 client."));
        assertTrue(ClientGroupRules.deleteProblem(3).contains("3 clients"));
    }
}
