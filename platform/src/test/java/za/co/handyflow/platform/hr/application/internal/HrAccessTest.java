package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class HrAccessTest {

    @Test
    void workingDetailsAreForTheOrdinaryHrPermissions() {
        assertThat(HrAccess.seesAll(Set.of("HR_READ"))).isTrue();
        assertThat(HrAccess.seesAll(Set.of("HR_MANAGE"))).isTrue();
        assertThat(HrAccess.seesAll(Set.of("PAYROLL_PREPARE"))).isTrue();
        assertThat(HrAccess.seesAll(Set.of("INVOICE_CREATE"))).isFalse();
    }

    @Test
    void theGeneralUserRightsDoNotOpenHr() {
        assertThat(HrAccess.seesAll(Set.of("USER_READ"))).isFalse();
        assertThat(HrAccess.seesAll(Set.of("USER_UPDATE"))).isFalse();
        assertThat(HrAccess.seesAll(Set.of("USER_READ", "HR_READ"))).isTrue();
    }

    private static final java.time.LocalDate TODAY = java.time.LocalDate.of(2027, 3, 1);

    @Test
    void payslipsAreForPayrollPayAccessOrTheOwnerOnceIssued() {
        assertThat(HrAccess.mayReadPayslip(Set.of("HR_READ"), false, true, TODAY)).isFalse();
        assertThat(HrAccess.mayReadPayslip(Set.of("HR_MANAGE", "USER_READ"), false, true, TODAY)).isFalse();
        assertThat(HrAccess.mayReadPayslip(Set.of("PAYROLL_READ"), false, true, TODAY)).isTrue();
        assertThat(HrAccess.mayReadPayslip(Set.of("HR_COMPENSATION_READ"), false, false, TODAY)).isTrue();
        assertThat(HrAccess.mayReadPayslip(Set.of(), true, true, TODAY)).isTrue();
        assertThat(HrAccess.mayReadPayslip(Set.of(), true, false, TODAY)).isFalse();
        assertThat(HrAccess.mayReadPayslip(Set.of("HR_READ"), true, true, TODAY)).isTrue();
        assertThat(HrAccess.staffMayReadPayslips(Set.of("PAYROLL_PREPARE"), TODAY)).isTrue();
        assertThat(HrAccess.staffMayReadPayslips(Set.of("HR_READ"), TODAY)).isFalse();
    }

    @Test
    void whatARoleLosesFromTheGeneralUserRights() {
        assertThat(HrAccess.lostFromUserRights(Set.of("USER_READ"))).containsExactly("list");
        assertThat(HrAccess.lostFromUserRights(Set.of("USER_UPDATE"))).containsExactly("manage");
        assertThat(HrAccess.lostFromUserRights(Set.of("USER_READ", "USER_UPDATE"))).containsExactly("list", "manage");
        assertThat(HrAccess.lostFromUserRights(Set.of("USER_READ", "HR_READ"))).isEmpty();
        assertThat(HrAccess.lostFromUserRights(Set.of("USER_READ", "HR_TEAM_READ"))).isEmpty();
        assertThat(HrAccess.lostFromUserRights(Set.of("USER_READ", "PAYROLL_PREPARE"))).isEmpty();
        assertThat(HrAccess.lostFromUserRights(Set.of("USER_UPDATE", "HR_MANAGE"))).isEmpty();
        assertThat(HrAccess.lostFromUserRights(Set.of("HR_READ"))).isEmpty();
        assertThat(HrAccess.lostFromUserRights(Set.of())).isEmpty();
    }

    @Test
    void aLineManagerSeesOnlyTheirTeamWithoutAnyPermission() {
        assertThat(HrAccess.teamOnly(Set.of(), true)).isTrue();
        assertThat(HrAccess.teamOnly(Set.of(), false)).isFalse();
        assertThat(HrAccess.teamOnly(Set.of("HR_TEAM_READ"), false)).isTrue();
        assertThat(HrAccess.teamOnly(Set.of("INVOICE_CREATE"), true)).isTrue();
        // HR staff and payroll staff are never narrowed because they also manage people
        assertThat(HrAccess.teamOnly(Set.of("HR_READ"), true)).isFalse();
        assertThat(HrAccess.teamOnly(Set.of("HR_MANAGE", "HR_TEAM_READ"), true)).isFalse();
        assertThat(HrAccess.teamOnly(Set.of("PAYROLL_PREPARE"), true)).isFalse();
    }

    @Test
    void howFarLeaveRightsReach() {
        assertThat(HrAccess.leaveScope(Set.of("HR_READ"))).isEqualTo(HrAccess.LeaveScope.ALL);
        assertThat(HrAccess.leaveScope(Set.of("HR_MANAGE"))).isEqualTo(HrAccess.LeaveScope.ALL);
        assertThat(HrAccess.leaveScope(Set.of("LEAVE_APPROVE"))).isEqualTo(HrAccess.LeaveScope.ALL);
        assertThat(HrAccess.leaveScope(Set.of("LEAVE_APPROVE", "HR_TEAM_READ"))).isEqualTo(HrAccess.LeaveScope.TEAM);
        assertThat(HrAccess.leaveScope(Set.of("HR_TEAM_READ"))).isEqualTo(HrAccess.LeaveScope.TEAM);
        assertThat(HrAccess.leaveScope(Set.of())).isEqualTo(HrAccess.LeaveScope.DIRECT_REPORTS);
        assertThat(HrAccess.leaveScope(Set.of("PAYROLL_PREPARE"))).isEqualTo(HrAccess.LeaveScope.DIRECT_REPORTS);
        assertThat(HrAccess.leaveScope(Set.of("USER_READ", "USER_UPDATE"))).isEqualTo(HrAccess.LeaveScope.DIRECT_REPORTS);
    }

    @Test
    void readingHrDoesNotShowPersonalDataOrPay() {
        Set<String> hr = Set.of("HR_READ", "HR_MANAGE", "USER_READ", "USER_UPDATE", "PAYROLL_RUN");
        assertThat(HrAccess.sensitive(hr)).isFalse();
        assertThat(HrAccess.compensation(hr)).isFalse();
    }

    @Test
    void thePersonalAndPayPermissionsAreSeparate() {
        assertThat(HrAccess.sensitive(Set.of("HR_SENSITIVE_READ"))).isTrue();
        assertThat(HrAccess.compensation(Set.of("HR_SENSITIVE_READ"))).isFalse();
        assertThat(HrAccess.compensation(Set.of("HR_COMPENSATION_READ"))).isTrue();
        assertThat(HrAccess.sensitive(Set.of("HR_COMPENSATION_READ"))).isFalse();
    }

    @Test
    void askingForAndDecidingOnAPayChangeAreDifferentPermissions() {
        assertThat(HrAccess.canAskForPayChange(Set.of("HR_COMPENSATION_MANAGE"))).isTrue();
        assertThat(HrAccess.canDecidePayChange(Set.of("HR_COMPENSATION_MANAGE"))).isFalse();
        assertThat(HrAccess.canDecidePayChange(Set.of("HR_COMPENSATION_APPROVE"))).isTrue();
        assertThat(HrAccess.canAskForPayChange(Set.of("HR_COMPENSATION_APPROVE"))).isFalse();
    }

    @Test
    void anyoneWhoCanDecideOrAskCanAlsoSeePay() {
        assertThat(HrAccess.compensation(Set.of("HR_COMPENSATION_MANAGE"))).isTrue();
        assertThat(HrAccess.compensation(Set.of("HR_COMPENSATION_APPROVE"))).isTrue();
    }

    @Test
    void aTeamManagerSeesOnlyTheirTeamUnlessGivenMore() {
        assertThat(HrAccess.teamOnly(Set.of("HR_TEAM_READ"))).isTrue();
        assertThat(HrAccess.teamOnly(Set.of("HR_TEAM_READ", "HR_READ"))).isFalse();
        assertThat(HrAccess.teamOnly(Set.of("INVOICE_CREATE"))).isFalse();
    }
}
