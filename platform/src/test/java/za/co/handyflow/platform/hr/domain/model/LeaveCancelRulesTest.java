package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class LeaveCancelRulesTest {
    private static final LocalDate TODAY = LocalDate.parse("2026-12-22");
    private static LocalDate d(String s) { return LocalDate.parse(s); }
    /** owner, approver, adjuster, manager */
    private static String p(String status, String start, String end, boolean o, boolean a, boolean j, boolean m) { return LeaveCancelRules.problem(status, d(start), d(end), TODAY, o, a, j, m); }

    @Test void aWaitingRequestCanBeCancelledByTheEmployeeAnApproverOrTheLineManagerOnly() {
        assertThat(p("PENDING", "2027-01-05", "2027-01-07", true, false, false, false) == null).isTrue();
        assertThat(p("PENDING", "2027-01-05", "2027-01-07", false, true, false, false) == null).isTrue();
        assertThat(p("PENDING", "2027-01-05", "2027-01-07", false, false, false, true) == null).isTrue();
        assertThat(p("PENDING", "2027-01-05", "2027-01-07", false, false, true, false)).as("adjusting balances is not enough for a waiting request").isNotNull();
        assertThat(p("PENDING", "2027-01-05", "2027-01-07", false, false, false, false)).contains("line manager");
    }

    @Test void approvedLeaveThatHasNotStartedCanBeCancelledByThoseAndByWhoMayAdjust() {
        for (boolean[] who : new boolean[][]{{true,false,false,false},{false,true,false,false},{false,false,true,false},{false,false,false,true}})
            assertThat(p("APPROVED", "2026-12-23", "2026-12-24", who[0], who[1], who[2], who[3]) == null).isTrue();
        assertThat(p("APPROVED", "2026-12-23", "2026-12-24", false, false, false, false)).isNotNull();
    }

    @Test void leaveThatIsRunningCanBeCancelledByAnAdjusterOrTheLineManagerButNotAnApproverOrTheEmployee() {
        assertThat(p("APPROVED", "2026-12-20", "2026-12-24", false, false, true, false) == null).isTrue();
        assertThat(p("APPROVED", "2026-12-20", "2026-12-24", false, false, false, true) == null).isTrue();
        assertThat(p("APPROVED", "2026-12-20", "2026-12-24", false, true, false, false)).contains("line manager while it is still running");
        assertThat(p("APPROVED", "2026-12-20", "2026-12-24", true, false, false, false)).isNotNull();
        assertThat(p("APPROVED", "2026-12-22", "2026-12-22", false, false, false, true) == null).as("starts and ends today").isTrue();
        assertThat(p("APPROVED", "2026-12-22", "2026-12-22", false, true, false, false)).as("an approver cannot cancel leave that starts today").isNotNull();
        assertThat(p("APPROVED", "2026-12-22", "2026-12-22", true, false, false, false)).isNotNull();
    }

    @Test void leaveThatHasFinishedNeedsSomeoneWhoMayAdjust() {
        assertThat(p("APPROVED", "2026-12-15", "2026-12-21", false, false, true, false) == null).isTrue();
        assertThat(p("APPROVED", "2026-12-15", "2026-12-21", false, false, false, true)).isNotNull();
        assertThat(p("APPROVED", "2026-12-15", "2026-12-21", true, true, false, true)).isNotNull();
    }

    @Test void aReasonIsNeededOnceLeaveHasStarted() {
        assertThat(LeaveCancelRules.reasonRequired(d("2026-12-23"), TODAY)).isFalse();
        assertThat(LeaveCancelRules.reasonRequired(d("2026-12-22"), TODAY)).isTrue();
        assertThat(LeaveCancelRules.reasonRequired(d("2026-12-01"), TODAY)).isTrue();
    }

    @Test void theNoticeNamesTheDatesTheManagerAndTheReasonOnly() {
        assertThat(LeaveCancelRules.notice("ANNUAL", d("2026-12-20"), d("2026-12-24"), "Sipho Zulu", "Needed on site")
                .equals("Your annual leave (2026-12-20 to 2026-12-24) was cancelled by your line manager, Sipho Zulu. Reason: Needed on site")).isTrue();
        assertThat(LeaveCancelRules.notice("SICK", d("2026-12-20"), d("2026-12-24"), " ", null).equals("Your sick leave (2026-12-20 to 2026-12-24) was cancelled by your line manager.")).isTrue();
        assertThat(LeaveCancelRules.notice("SICK", d("2026-12-20"), d("2026-12-24"), null, "  ").endsWith("line manager.")).isTrue();
    }
}
