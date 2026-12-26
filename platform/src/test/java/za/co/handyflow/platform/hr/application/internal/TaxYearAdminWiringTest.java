package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Source checks for entering and approving a tax year, and for the migration that locks approved years. */
class TaxYearAdminWiringTest {

    private static final Path HR = Path.of("src/main/java/za/co/handyflow/platform/hr");
    private static final Path SQL = Path.of("src/main/resources/db/migration/V1451__hr_tax_year_admin.sql");

    private static String read(String file) throws IOException { return Files.readString(HR.resolve(file)); }

    private static String between(String text, String from, String to) {
        int a = text.indexOf(from);
        assertThat(a >= 0).as("missing: " + from).isTrue();
        int b = text.indexOf(to, a + from.length());
        return text.substring(a, b < 0 ? text.length() : b);
    }

    @Test
    void aDraftIsCheckedBeforeItIsSavedAndAnApprovedYearCannotBeReplaced() throws IOException {
        String s = read("application/internal/TaxYearAdminService.java");
        String m = between(s, "public TaxYearDetailResponse saveDraft(", "/** Approves a draft");
        assertThat(m.contains("TaxYearRules.problems(draft)")).isTrue();
        assertThat(m.contains("if (!problems.isEmpty()) throw new IllegalArgumentException")).isTrue();
        assertThat(m.contains("if (\"APPROVED\".equals(status)) throw new IllegalStateException")).isTrue();
        assertThat(m.contains("'DRAFT', ?, ?, now())")).isTrue();
        assertThat(m.indexOf("TaxYearRules.problems(draft)") < m.indexOf("INSERT INTO hr_statutory_tax_years")).isTrue();
        assertThat(m.contains("TaxYearRules.label(r.taxYear())") && m.contains("TaxYearRules.startOf(r.taxYear())") && m.contains("TaxYearRules.endOf(r.taxYear())")).isTrue();
    }

    @Test
    void approvalNeedsASecondPersonAndConsistentFiguresAsStored() throws IOException {
        String s = read("application/internal/TaxYearAdminService.java");
        String m = between(s, "public TaxYearDetailResponse approve(", "/** Throws a draft away");
        assertThat(m.contains("if (!\"DRAFT\".equals(d.status())) throw new IllegalStateException")).isTrue();
        assertThat(m.contains("TaxYearRules.approvalProblem(d.preparedBy(), adminId, note)")).isTrue();
        assertThat(m.contains("if (why != null) throw new IllegalStateException(why)")).isTrue();
        assertThat(m.contains("if (!d.problems().isEmpty()) throw new IllegalStateException")).isTrue();
        assertThat(m.contains("WHERE tax_year = ? AND status = 'DRAFT'")).isTrue();
        assertThat(m.indexOf("approvalProblem") < m.indexOf("UPDATE hr_statutory_tax_years")).isTrue();
    }

    @Test
    void onlyADraftCanBeDiscardedAndClearingNeverTouchesAnApprovedRow() throws IOException {
        String s = read("application/internal/TaxYearAdminService.java");
        assertThat(between(s, "public void discard(", "@Transactional(readOnly = true)").contains("if (!\"DRAFT\".equals(d.status())) throw new IllegalStateException")).isTrue();
        assertThat(s.contains("DELETE FROM hr_statutory_tax_years WHERE tax_year = ? AND status = 'DRAFT'")).isTrue();
    }

    @Test
    void theOutlookAsksPayrollWhichYearsAreUsable() throws IOException {
        String s = read("application/internal/TaxYearAdminService.java");
        String m = between(s, "public TaxYearOutlookResponse outlook(", "private void clear(");
        assertThat(m.contains("rules.find(current).isPresent()") && m.contains("rules.find(next).isPresent()")).isTrue();
        assertThat(m.contains("TaxYearOutlookRules.warn(today, currentReady, nextReady)")).isTrue();
        assertThat(m.contains("int current = TaxYearRules.taxYearOf(today), next = current + 1;")).isTrue();
    }

    @Test
    void theAdminEndpointsAreForPlatformAdministratorsOnly() throws IOException {
        String c = read("api/TaxYearAdminController.java");
        assertThat(c.contains("@RequestMapping(\"/api/v1/admin/hr/tax-years\")")).isTrue();
        assertThat(c.contains("@PreAuthorize(\"hasAuthority('ADMIN_STATUTORY_MANAGE')\")")).isTrue();
        assertThat(c.contains("service.saveDraft(req, adminId(auth))") && c.contains("service.approve(taxYear, adminId(auth)")).isTrue();
        String h = read("api/HrController.java");
        String m = between(h, "@GetMapping(\"/statutory/outlook\")", "public ResponseEntity");
        assertThat(m.contains("PayrollAccess).canConfigure(authentication)")).isTrue();
        assertThat(h.contains("taxYearAdminService.outlook(BusinessTime.sastToday())")).isTrue();
    }

    @Test
    void theMigrationLocksApprovedYearsAndTheirLines() throws IOException {
        String sql = Files.readString(SQL);
        assertThat(sql.contains("ADD COLUMN IF NOT EXISTS prepared_by UUID")).isTrue();
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON hr_statutory_tax_years")).isTrue();
        assertThat(sql.contains("BEFORE INSERT OR UPDATE OR DELETE ON hr_tax_tables")).isTrue();
        assertThat(sql.contains("BEFORE INSERT OR UPDATE OR DELETE ON hr_tax_rebates")).isTrue();
        assertThat(sql.contains("tax_year = y AND status = 'APPROVED'")).isTrue();
        // the migration loads no year's figures
        assertThat(sql.contains("INSERT INTO hr_tax_tables") || sql.contains("INSERT INTO hr_statutory_tax_years")).isFalse();
    }
}
