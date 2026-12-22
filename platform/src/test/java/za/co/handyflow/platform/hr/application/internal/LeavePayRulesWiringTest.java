package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Reads the source to pin the points that keep leave pay rules off until chosen, and recorded when set. */
class LeavePayRulesWiringTest {

    private static final Path MAIN = Path.of("src/main");

    private static String read(String rel) throws IOException { return Files.readString(MAIN.resolve(rel)); }

    private static final String HR = "java/za/co/handyflow/platform/hr/";

    @Test
    @DisplayName("Payroll looks at reduced-pay leave only when a company has chosen it, and the rule service is optional")
    void payrollOnlyWhenChosen() throws IOException {
        String s = read(HR + "application/internal/PayrollService.java");
        assertThat(s.contains("@org.springframework.beans.factory.annotation.Autowired(required = false)\n    LeavePayRuleService leavePayRules;")).isTrue();
        assertThat(s.contains("leavePayRules == null ? java.util.Map.<String, LeavePayRules.Rule>of() : leavePayRules.chosen(tenantId)")).isTrue();
        assertThat(s.contains("if (!reducedTypes.isEmpty()) {")).isTrue();
        assertThat(s.contains("leaveRepo.approvedOfTypesIn(tenantId, reducedTypes,")).isTrue();
        assertThat(s.contains("days.multiply(LeavePayRules.deductedShare(r.getLeaveType(), leaveRules))")).isTrue();
        assertThat(s.contains("if (unpaid.signum() > 0) { unpaidDays.merge(r.getEmployeeId(), unpaid, BigDecimal::add); reducedLeave.add(r.getEmployeeId()); }")).isTrue();
        // The unpaid leave deduction that already existed is untouched.
        assertThat(s.contains("leaveRepo.approvedUnpaidIn(tenantId, run.getPeriodStart(), run.getPeriodEnd())")).isTrue();
        assertThat(s.contains("if (!reducedLeave.isEmpty())")).isTrue();
    }

    @Test
    @DisplayName("Setting a rule needs a valid rule, a reason and a known user, and writes the history")
    void settingIsRecorded() throws IOException {
        String s = read(HR + "application/internal/LeavePayRuleService.java");
        assertThat(s.contains("LeavePayRules.problem(type, mode, percent)")).isTrue();
        assertThat(s.contains("reason.trim().length() < 5")).isTrue();
        assertThat(s.contains("if (actor == null) throw")).isTrue();
        assertThat(s.contains("INSERT INTO hr_leave_pay_rule_history")).isTrue();
        assertThat(s.indexOf("LeavePayRules.problem(type, mode, percent)") < s.indexOf("INSERT INTO hr_leave_pay_rules")).isTrue();
        assertThat(s.indexOf("INSERT INTO hr_leave_pay_rules") < s.indexOf("INSERT INTO hr_leave_pay_rule_history")).isTrue();
        assertThat(s.contains("LeavePayRules.PERCENT.equals(mode) ? percent.setScale(2")).isTrue();
    }

    @Test
    @DisplayName("Only payroll configuration admins set a rule")
    void whoMaySet() throws IOException {
        String c = read(HR + "api/LeavePayRuleController.java");
        String put = c.substring(c.indexOf("@PutMapping"), c.indexOf("public ResponseEntity", c.indexOf("@PutMapping")));
        assertThat(put.contains("PayrollAccess).canConfigure(authentication)")).isTrue();
        assertThat(put.contains("HR_MANAGE")).isFalse();
        assertThat(put.contains("isAuthenticated")).isFalse();
    }

    @Test
    @DisplayName("The migration changes nothing for existing companies: no rules are inserted, and the history cannot be edited")
    void migration() throws IOException {
        String m = read("resources/db/migration/V1452__hr_leave_pay_rules.sql");
        assertThat(m.contains("INSERT INTO hr_leave_pay_rules")).isFalse();
        assertThat(m.contains("BEFORE UPDATE OR DELETE ON hr_leave_pay_rule_history")).isTrue();
        assertThat(m.contains("CHECK (leave_type IN ('MATERNITY','PATERNITY','STUDY','PARENTAL'))")).isTrue();
        assertThat(m.contains("'STUDY','PARENTAL')")).isTrue();
        assertThat(m.contains("pay_percent > 0 AND pay_percent < 100")).isTrue();
    }
}
