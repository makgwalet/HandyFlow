package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ConfidentialityRulesTest {
    private static final UUID CREATOR = UUID.randomUUID(), NAMED = UUID.randomUUID(), OTHER = UUID.randomUUID();

    @Test
    void anOrdinaryContractIsOpenToEveryone() {
        assertTrue(ConfidentialityRules.canOpen(false, CREATOR, OTHER, List.of(), false));
    }

    @Test
    void aConfidentialOneOpensForCreatorNamedPeopleAndOverrideOnly() {
        assertTrue(ConfidentialityRules.canOpen(true, CREATOR, CREATOR, List.of(), false));
        assertTrue(ConfidentialityRules.canOpen(true, CREATOR, NAMED, List.of(NAMED), false));
        assertTrue(ConfidentialityRules.canOpen(true, CREATOR, OTHER, List.of(NAMED), true));
        assertFalse(ConfidentialityRules.canOpen(true, CREATOR, OTHER, List.of(NAMED), false));
        assertFalse(ConfidentialityRules.canOpen(true, null, OTHER, List.of(), false));
        assertFalse(ConfidentialityRules.canOpen(true, CREATOR, null, List.of(), true));
    }

    @Test
    void onlyTheCreatorOrOverrideChangesIt() {
        assertTrue(ConfidentialityRules.canChange(CREATOR, CREATOR, false));
        assertTrue(ConfidentialityRules.canChange(CREATOR, OTHER, true));
        assertFalse(ConfidentialityRules.canChange(CREATOR, NAMED, false));
        assertFalse(ConfidentialityRules.canChange(CREATOR, null, true));
    }
}
