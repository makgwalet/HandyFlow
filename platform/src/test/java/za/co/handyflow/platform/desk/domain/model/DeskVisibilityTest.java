package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.desk.domain.model.DeskVisibility.Facts;
import za.co.handyflow.platform.desk.domain.model.DeskVisibility.Viewer;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DeskVisibilityTest {

    UUID me = UUID.randomUUID(), other = UUID.randomUUID();
    Viewer plain = new Viewer(me, false, false), manager = new Viewer(me, true, false), confidential = new Viewer(me, false, true);
    Facts open = new Facts(false, other, other, null, false, false);
    Facts secret = new Facts(true, other, other, null, true, false);

    @Test void ordinaryStaffDoNotSeeOthersTickets() {
        assertThat(DeskVisibility.canSee(plain, open)).isFalse();
        assertThat(DeskVisibility.canSee(confidential, open)).isFalse();
    }

    @Test void managersSeeOrdinaryTickets() {
        assertThat(DeskVisibility.canSee(manager, open)).isTrue();
    }

    @Test void creatorAssigneeApproverAndTeamSeeTheirTickets() {
        assertThat(DeskVisibility.canSee(plain, new Facts(false, me, null, null, false, false))).isTrue();
        assertThat(DeskVisibility.canSee(plain, new Facts(false, other, me, null, false, false))).isTrue();
        assertThat(DeskVisibility.canSee(plain, new Facts(false, other, other, me, false, false))).isTrue();
        assertThat(DeskVisibility.canSee(plain, new Facts(false, null, null, null, true, false))).isTrue();
    }

    @Test void theInternalChannelGivesNoAccessByItself() {
        // Visibility depends on nothing but the facts above: there is no channel input at all.
        assertThat(DeskVisibility.canSee(plain, new Facts(false, null, null, null, false, false))).isFalse();
    }

    @Test void confidentialTicketsAreNotOpenedByManagersOrTeams() {
        assertThat(DeskVisibility.canSee(manager, secret)).isFalse();
        assertThat(DeskVisibility.canSee(plain, secret)).isFalse();
    }

    @Test void confidentialTicketsOpenToHoldersListedAndInvolvedPeople() {
        assertThat(DeskVisibility.canSee(confidential, secret)).isTrue();
        assertThat(DeskVisibility.canSee(plain, new Facts(true, other, other, null, false, true))).isTrue();
        assertThat(DeskVisibility.canSee(plain, new Facts(true, me, null, null, false, false))).isTrue();
        assertThat(DeskVisibility.canSee(plain, new Facts(true, other, me, null, false, false))).isTrue();
    }

    @Test void aSupportSessionWithoutAUserSeesOnlyWhatItsPermissionsAllow() {
        assertThat(DeskVisibility.canSee(new Viewer(null, true, false), open)).isTrue();
        assertThat(DeskVisibility.canSee(new Viewer(null, true, false), secret)).isFalse();
        assertThat(DeskVisibility.canSee(null, open)).isFalse();
    }

    @Test void onlyInvolvedPeopleOrHoldersChangeTheRestriction() {
        assertThat(DeskVisibility.mayChangeRestriction(plain, new Facts(true, me, null, null, false, false))).isTrue();
        assertThat(DeskVisibility.mayChangeRestriction(plain, new Facts(true, other, other, null, false, true))).isFalse();
        assertThat(DeskVisibility.mayChangeRestriction(confidential, secret)).isTrue();
        assertThat(DeskVisibility.mayChangeRestriction(manager, open)).isFalse();
    }

    @Test void categoryAndAccessListChecks() {
        assertThat(DeskVisibility.cleanCategory(" hr ")).isEqualTo("HR");
        assertThat(DeskVisibility.cleanCategory("x")).isNull();
        assertThat(DeskVisibility.categoryProblem("LEGAL")).isNull();
        assertThat(DeskVisibility.categoryProblem("")).isNotNull();
        assertThat(DeskVisibility.accessListProblem(25)).isNull();
        assertThat(DeskVisibility.accessListProblem(26)).isNotNull();
    }
}
