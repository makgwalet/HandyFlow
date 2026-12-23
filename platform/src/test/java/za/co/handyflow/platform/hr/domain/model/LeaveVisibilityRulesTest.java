package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.dto.LeaveRequestResponse;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** What a line manager sees of a leave request (0957): no free-text reason or certificate flag for private types or finished leave; HR sees all. */
class LeaveVisibilityRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    private static LeaveRequestResponse req(String type, String status, LocalDate end) {
        return new LeaveRequestResponse(UUID.randomUUID(), UUID.randomUUID(), "Ann", type, end.minusDays(2), end, new BigDecimal("3"),
                "my private reason", status, "not enough cover", Instant.EPOCH, false, true, true);
    }

    @Test void sickFamilyAndMaternityAreHiddenFromAManagerWhateverTheStatus() {
        for (String t : new String[]{"SICK", "FAMILY_RESPONSIBILITY", "MATERNITY"}) {
            LeaveRequestResponse r = LeaveVisibilityRules.forViewer(req(t, "PENDING", TODAY.plusDays(5)), false, TODAY);
            assertThat(r.reason() == null).isTrue();
            assertThat(!r.medicalCertificate() && !r.certificateExpected()).isTrue();
        }
    }

    @Test void finishedApprovedLeaveIsHiddenButUpcomingAndRunningLeaveKeepsItsReason() {
        assertThat(LeaveVisibilityRules.forViewer(req("ANNUAL", "APPROVED", TODAY.minusDays(1)), false, TODAY).reason() == null).isTrue();
        assertThat(LeaveVisibilityRules.forViewer(req("ANNUAL", "APPROVED", TODAY), false, TODAY).reason()).isEqualTo("my private reason");
        assertThat(LeaveVisibilityRules.forViewer(req("ANNUAL", "PENDING", TODAY.minusDays(1)), false, TODAY).reason()).isEqualTo("my private reason");
    }

    @Test void datesTypeDaysStatusAndTheApproversReasonAlwaysShow() {
        LeaveRequestResponse in = req("SICK", "APPROVED", TODAY.minusDays(3));
        LeaveRequestResponse out = LeaveVisibilityRules.forViewer(in, false, TODAY);
        assertThat(out.leaveType()).isEqualTo("SICK");
        assertThat(out.startDate()).isEqualTo(in.startDate());
        assertThat(out.endDate()).isEqualTo(in.endDate());
        assertThat(out.daysRequested()).isEqualTo(in.daysRequested());
        assertThat(out.status()).isEqualTo("APPROVED");
        assertThat(out.rejectionReason()).isEqualTo("not enough cover");
        assertThat(out.employeeName()).isEqualTo("Ann");
    }

    @Test void hrSeesEverything() {
        LeaveRequestResponse in = req("SICK", "APPROVED", TODAY.minusDays(3));
        assertThat(LeaveVisibilityRules.forViewer(in, true, TODAY) == in).isTrue();
    }

    @Test void theListAppliesTheRuleAndOnlyHrRightsSeeEverything() throws IOException {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/application/internal/LeaveService.java"));
        int at = s.indexOf("public Page<LeaveRequestResponse> requestsFor(");
        String body = s.substring(at, s.indexOf("/** @param onlyEmployees", at));
        assertThat(body.contains("LeaveVisibilityRules.forViewer(r, fullDetail, today)")).isTrue();
        assertThat(body.contains("held.contains(\"HR_READ\") || held.contains(\"HR_MANAGE\") || held.contains(\"HR_SENSITIVE_READ\")")).isTrue();
        assertThat(body.contains("LEAVE_APPROVE") || body.contains("HR_TEAM_READ")).isFalse();
    }
}
