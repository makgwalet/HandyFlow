package za.co.handyflow.platform.contracting.domain;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.contracting.domain.model.StaffProposalNoticeRules;
import za.co.handyflow.platform.contracting.domain.model.StaffProposalNoticeRules.Action;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class StaffProposalNoticeRulesTest {
    @Test
    void sendsALinkOnlyWhenThePartyHasNoWorkingOne() {
        assertEquals(Action.ISSUE_LINK, StaffProposalNoticeRules.decide(true, true, true, false));
        assertEquals(Action.NOTICE_ONLY, StaffProposalNoticeRules.decide(true, true, true, true));
    }

    @Test
    void sendsNothingWithoutAnEmailAnOpenNegotiationOrANegotiableContract() {
        assertEquals(Action.NONE, StaffProposalNoticeRules.decide(false, true, true, false));
        assertEquals(Action.NONE, StaffProposalNoticeRules.decide(true, false, true, false));
        assertEquals(Action.NONE, StaffProposalNoticeRules.decide(true, true, false, true));
    }

    @Test
    void oneEmailPerPartyInTenMinutes() {
        Instant t = Instant.parse("2026-12-13T10:00:00Z");
        assertFalse(StaffProposalNoticeRules.tooSoon(null, t));
        assertTrue(StaffProposalNoticeRules.tooSoon(t, t.plusSeconds(9 * 60)));
        assertFalse(StaffProposalNoticeRules.tooSoon(t, t.plusSeconds(10 * 60)));
    }
}
