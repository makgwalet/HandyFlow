package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Recurring taxable earnings are wired into the pay run as part of the pay tax is worked on, and shown as other earnings (audit 3.5). */
class RecurringEarningWiringTest {

    private static final String MAIN = "src/main/java/za/co/handyflow/platform/hr/";

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test
    void theAllowanceJoinsThePayTaxIsWorkedOnButIsKeptOutOfTheBasicSalaryLine() throws IOException {
        String s = read(MAIN + "application/internal/PayrollService.java");
        assertThat(s.contains("PayPeriodRules.share(allowanceMonthly.get(emp.getId()), pay)")).isTrue();
        assertThat(s.contains("new PayrollEngine.Period(pay.paid().add(allowance), travel, pension, payout,")).isTrue();
        assertThat(s.contains("result.grossSalary().subtract(allowance), result.travelAllowance(),")).isTrue();
        int set = s.indexOf("slip.setRecurringEarnings(allowance)"), apply = s.indexOf("slip.applyCalculations(");
        assertThat(set > 0 && apply > set).isTrue();
        assertThat(s.contains("recurringEarnings.monthlyFor(tenantId, run.getPeriodStart(), run.getPeriodEnd())")).isTrue();
        assertThat(s.contains("Autowired(required = false)\n    RecurringEarningService recurringEarnings;")).isTrue();
    }

    @Test
    void theSlipKeepsTheAllowanceAsOtherEarningsWhichTheCertificateAlreadyCarries() throws IOException {
        String slip = read(MAIN + "domain/model/HrPayslip.java");
        assertThat(slip.contains("public void setRecurringEarnings(BigDecimal amount) { this.otherEarnings = amount == null ? BigDecimal.ZERO : amount; }")).isTrue();
        assertThat(slip.contains(".add(travelAllowance).add(otherEarnings)")).isTrue(); // so the total earnings are unchanged by the split
        assertThat(read(MAIN + "domain/model/TaxCertificateRules.java").contains("\"3713\", \"Other taxable allowances\", t.otherEarnings()")).isTrue();
        assertThat(read(MAIN + "application/internal/PayslipPdfGenerator.java").contains("\"Other earnings\", \"Regular allowances\"")).isTrue();
    }

    @Test
    void onlyActiveAllowancesInThePeriodAreCounted() throws IOException {
        String s = read(MAIN + "application/internal/RecurringEarningService.java");
        assertThat(s.contains("status = 'ACTIVE' AND start_date <= ?")).isTrue();
        assertThat(s.contains("RecurringEarningRules.appliesTo(")).isTrue();
        assertThat(s.contains("DELETE FROM hr_recurring_earnings")).isFalse();
        assertThat(s.contains("actor.equals(emp.get(0)[0])") && s.contains("BusinessTime.sastToday()") && !s.contains("LocalDate.now()")).isTrue();
    }

    @Test
    void readingIsForReviewersAndWritingForPreparers() throws IOException {
        String c = read(MAIN + "api/RecurringEarningController.java");
        assertThat(c.contains("READ = \"T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canReview(authentication)\"")).isTrue();
        assertThat(c.contains("WRITE = \"T(za.co.handyflow.platform.hr.application.internal.PayrollAccess).canPrepare(authentication)\"")).isTrue();
        for (String m : new String[]{"@PostMapping(\"/employees/{employeeId}/recurring-earnings\")", "@PostMapping(\"/recurring-earnings/{id}/pause\")",
                "@PostMapping(\"/recurring-earnings/{id}/resume\")", "@PostMapping(\"/recurring-earnings/{id}/cancel\")", "@PostMapping(\"/recurring-earnings/{id}/amount\")"}) {
            int i = c.indexOf(m);
            assertThat(i > 0 && c.substring(i, c.indexOf("public", i)).contains("@PreAuthorize(WRITE)")).as(m).isTrue();
        }
        for (String m : new String[]{"@GetMapping(\"/recurring-earnings\")", "@GetMapping(\"/recurring-earnings/{id}\")"}) {
            int i = c.indexOf(m);
            assertThat(i > 0 && c.substring(i, c.indexOf("public", i)).contains("@PreAuthorize(READ)")).as(m).isTrue();
        }
    }

    @Test
    void theHistoryCannotBeEditedAndEveryAllowanceNamesItsBasis() throws IOException {
        String sql = read("src/main/resources/db/migration/V1460__hr_recurring_earnings.sql");
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON hr_recurring_earning_events")).isTrue();
        assertThat(sql.contains("basis        VARCHAR(300)   NOT NULL CHECK")).isTrue();
    }
}
