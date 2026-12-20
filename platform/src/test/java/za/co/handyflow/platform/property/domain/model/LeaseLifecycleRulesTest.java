package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class LeaseLifecycleRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 20);
    private static final Set<String> MANAGER = Set.of("PROPERTY_MANAGE");
    private static final Set<String> REVIEWER = Set.of("PROPERTY_APPROVE");
    private static final Set<String> ADMIN = Set.of("PROPERTY_ADMIN");

    private static String p(String from, String to, Set<String> perms, boolean system, String reason, String evidence, boolean same, boolean signed, LocalDate start) {
        return LeaseLifecycleRules.problem(from, to, perms, system, reason, evidence, same, signed, start, TODAY);
    }

    @Test void nobodyCanTypeActiveOrSignedOrScheduled() {
        assertNotNull(p("SIGNED", "ACTIVE", ADMIN, false, "because", null, false, true, TODAY));
        assertNotNull(p("PENDING_SIGNATURES", "SIGNED", ADMIN, false, "because", null, false, true, TODAY));
        assertNotNull(p("SIGNED", "SCHEDULED", ADMIN, false, "because", null, false, true, TODAY));
        assertNotNull(p("DRAFT", "ACTIVE", ADMIN, false, "because", null, false, true, TODAY));
    }

    @Test void signedNeedsBothSignatures() {
        assertNotNull(p("PENDING_SIGNATURES", "SIGNED", Set.of(), true, "signed", null, false, false, TODAY));
        assertNull(p("PENDING_SIGNATURES", "SIGNED", Set.of(), true, "signed", null, false, true, TODAY));
    }

    @Test void notActiveBeforeStartDate() {
        assertNotNull(p("SCHEDULED", "ACTIVE", Set.of(), true, "start", null, false, true, TODAY.plusDays(1)));
        assertNull(p("SCHEDULED", "ACTIVE", Set.of(), true, "start", null, false, true, TODAY));
    }

    @Test void systemNextFollowsStartDate() {
        assertEquals("SCHEDULED", LeaseLifecycleRules.systemNext("SIGNED", TODAY.plusDays(5), TODAY));
        assertEquals("ACTIVE", LeaseLifecycleRules.systemNext("SIGNED", TODAY, TODAY));
        assertNull(LeaseLifecycleRules.systemNext("SCHEDULED", TODAY.plusDays(1), TODAY));
        assertEquals("ACTIVE", LeaseLifecycleRules.systemNext("SCHEDULED", TODAY, TODAY));
        assertNull(LeaseLifecycleRules.systemNext("ACTIVE", TODAY, TODAY));
    }

    @Test void reviewerMustBeSomeoneElse() {
        assertNotNull(p("UNDER_REVIEW", "PENDING_SIGNATURES", REVIEWER, false, null, null, true, false, TODAY));
        assertNull(p("UNDER_REVIEW", "PENDING_SIGNATURES", REVIEWER, false, null, null, false, false, TODAY));
        assertNotNull(p("UNDER_REVIEW", "PENDING_SIGNATURES", MANAGER, false, null, null, false, false, TODAY));
    }

    @Test void managerPreparesAndAdminTerminates() {
        assertNull(p("DRAFT", "UNDER_REVIEW", MANAGER, false, null, null, false, false, TODAY));
        assertNotNull(p("DRAFT", "UNDER_REVIEW", REVIEWER, false, null, null, false, false, TODAY));
        assertNotNull(p("NOTICE_GIVEN", "TERMINATED", MANAGER, false, "notice", "letter 12 Dec", false, false, TODAY));
        assertNull(p("NOTICE_GIVEN", "TERMINATED", ADMIN, false, "notice", "letter 12 Dec", false, false, TODAY));
    }

    @Test void terminationAndCancellationNeedReasonAndEvidence() {
        assertEquals("A reason is needed.", p("NOTICE_GIVEN", "TERMINATED", ADMIN, false, "", "x letter", false, false, TODAY));
        assertTrue(p("NOTICE_GIVEN", "TERMINATED", ADMIN, false, "notice", "", false, false, TODAY).startsWith("Supporting evidence"));
        assertTrue(p("DRAFT", "CANCELLED", ADMIN, false, "mistake", null, false, false, TODAY).startsWith("Supporting evidence"));
    }

    @Test void endedLeasesCannotComeBack() {
        assertNotNull(p("EXPIRED", "ACTIVE", ADMIN, false, "reason", null, false, false, TODAY));
        assertNotNull(p("TERMINATED", "ACTIVE", ADMIN, false, "reason", null, false, false, TODAY));
        assertNotNull(p("CANCELLED", "DRAFT", ADMIN, false, "reason", null, false, false, TODAY));
    }

    @Test void sideProcessesGoAndReturn() {
        assertNull(p("ACTIVE", "NOTICE_GIVEN", MANAGER, false, "tenant gave notice", null, false, false, TODAY));
        assertNull(p("NOTICE_GIVEN", "ACTIVE", MANAGER, false, "notice withdrawn", null, false, false, TODAY));
        assertEquals("NOTICE_GIVEN", LeaseLifecycleRules.effective("ACTIVE", "NOTICE_GIVEN"));
        assertEquals("ACTIVE", LeaseLifecycleRules.effective("ACTIVE", null));
    }
}
