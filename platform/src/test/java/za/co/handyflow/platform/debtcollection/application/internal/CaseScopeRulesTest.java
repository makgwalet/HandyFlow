package za.co.handyflow.platform.debtcollection.application.internal;

import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CaseScopeRulesTest {

    private final UUID team = UUID.randomUUID(), other = UUID.randomUUID(), me = UUID.randomUUID(), someone = UUID.randomUUID();

    @Test void seesAllSeesEverything() { assertTrue(CaseScopeRules.canAccess(true, Set.of(), me, team, someone)); }
    @Test void caseWithNoTeamIsOpenToAll() { assertTrue(CaseScopeRules.canAccess(false, Set.of(), me, null, someone)); }
    @Test void myTeamsCaseIsVisible() { assertTrue(CaseScopeRules.canAccess(false, Set.of(team), me, team, someone)); }
    @Test void otherTeamsCaseIsHidden() { assertFalse(CaseScopeRules.canAccess(false, Set.of(team), me, other, someone)); }
    @Test void assignedToMeIsVisibleEvenInOtherTeam() { assertTrue(CaseScopeRules.canAccess(false, Set.of(team), me, other, me)); }
    @Test void noUserNoTeamsIsHidden() { assertFalse(CaseScopeRules.canAccess(false, null, null, other, null)); }

    @Test void caseIdParsedFromUrl() {
        UUID id = UUID.randomUUID();
        assertEquals(id, CaseScopeRules.caseIdIn("/api/v1/debtcollection/cases/" + id));
        assertEquals(id, CaseScopeRules.caseIdIn("/api/v1/debtcollection/cases/" + id + "/settlement-offers"));
    }

    @Test void nonCaseUrlsAreNotMatched() {
        assertNull(CaseScopeRules.caseIdIn("/api/v1/debtcollection/cases/count"));
        assertNull(CaseScopeRules.caseIdIn("/api/v1/debtcollection/cases/outstanding-invoices"));
        assertNull(CaseScopeRules.caseIdIn("/api/v1/debtcollection/teams/" + UUID.randomUUID()));
    }

    @Test void teamName() {
        assertNotNull(CaseScopeRules.teamNameProblem(" "));
        assertNotNull(CaseScopeRules.teamNameProblem("x".repeat(101)));
        assertNull(CaseScopeRules.teamNameProblem("Retail"));
    }

    @Test void recordUrlsAreTracedToACase() {
        UUID id = UUID.randomUUID();
        assertEquals(java.util.List.of("write-off-requests", id.toString()), java.util.List.of(CaseScopeRules.resourceIn("/api/v1/debtcollection/write-off-requests/" + id + "/approve")));
        assertEquals(java.util.List.of("payment-plans", id.toString()), java.util.List.of(CaseScopeRules.resourceIn("/api/v1/debtcollection/payment-plans/" + id)));
        assertNull(CaseScopeRules.resourceIn("/api/v1/debtcollection/write-off-requests/pending"));
        assertNull(CaseScopeRules.resourceIn("/api/v1/debtcollection/teams/" + id));
        assertNull(CaseScopeRules.resourceIn("/api/v1/debtcollection/webhooks/" + id));
        assertNull(CaseScopeRules.resourceIn("/api/v1/debtcollection/cases/" + id));
    }
}
