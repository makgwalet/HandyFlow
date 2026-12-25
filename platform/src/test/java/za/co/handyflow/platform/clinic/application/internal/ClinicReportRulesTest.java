package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The pure rules behind the Clinic reports (patch 1003), and a scan that the queries and the screens keep to the practice. */
class ClinicReportRulesTest {

    private static final LocalDate D1 = LocalDate.of(2026, 12, 1);

    private static String msg(Runnable r) {
        try { r.run(); return null; } catch (IllegalArgumentException e) { return e.getMessage(); }
    }

    @Test void aPeriodNeedsBothDays() {
        assertThat(msg(() -> ClinicReportRules.checkPeriod(null, D1)) != null).isTrue();
        assertThat(msg(() -> ClinicReportRules.checkPeriod(D1, null)) != null).isTrue();
    }

    @Test void theFirstDayCannotBeAfterTheLast() {
        assertThat(msg(() -> ClinicReportRules.checkPeriod(D1.plusDays(1), D1))).isEqualTo("The first day cannot be after the last day.");
    }

    @Test void oneDayIsAllowed() {
        assertThat(msg(() -> ClinicReportRules.checkPeriod(D1, D1))).isNull();
    }

    @Test void aWholeYearIsAllowedButNotMore() {
        assertThat(msg(() -> ClinicReportRules.checkPeriod(D1, D1.plusDays(365)))).isNull();   // 366 days
        assertThat(msg(() -> ClinicReportRules.checkPeriod(D1, D1.plusDays(366))) != null).isTrue(); // 367 days
    }

    private static List<Object> row(Object... c) { return new ArrayList<>(List.of(c)); }

    @Test void totalRowSumsMoneyAndCounts() {
        List<List<Object>> rows = List.of(row("a", new BigDecimal("1.50"), 2L), row("b", new BigDecimal("2.25"), 3L));
        List<List<Object>> out = ClinicReportRules.withTotal(rows, 3, 1);
        assertThat(out.size() == 3).isTrue();
        assertThat(out.get(2).get(0)).isEqualTo("Total");
        assertThat(((BigDecimal) out.get(2).get(1)).compareTo(new BigDecimal("3.75")) == 0).isTrue();
        assertThat(out.get(2).get(2)).isEqualTo(5L);
    }

    @Test void noRowsMeansNoTotalRow() {
        assertThat(ClinicReportRules.withTotal(List.of(), 3, 1).isEmpty()).isTrue();
    }

    @Test void columnsBeforeTheFirstSumColumnAreLeftBlankOnTheTotalRow() {
        List<List<Object>> out = ClinicReportRules.withTotal(List.of(row("a", "x", 1L), row("b", "y", 2L)), 3, 2);
        assertThat(out.get(2).get(1)).isEqualTo("");
        assertThat(out.get(2).get(2)).isEqualTo(3L);
    }

    @Test void theInputRowsAreNotChanged() {
        List<List<Object>> rows = List.of(row("a", 1L));
        ClinicReportRules.withTotal(rows, 2, 1);
        assertThat(rows.size() == 1).isTrue();
    }

    @Test void moneyInCsvHasTwoDecimalsAndADot() {
        assertThat(ClinicReportRules.cell(new BigDecimal("5"))).isEqualTo("5.00");
        assertThat(ClinicReportRules.cell(new BigDecimal("1234.565"))).isEqualTo("1234.57");
        assertThat(ClinicReportRules.cell(new BigDecimal("-3.1"))).isEqualTo("-3.10");
    }

    @Test void countsInCsvAreWholeNumbers() {
        assertThat(ClinicReportRules.cell(7L)).isEqualTo("7");
        assertThat(ClinicReportRules.cell(-2)).isEqualTo("-2");
    }

    @Test void nullIsEmpty() { assertThat(ClinicReportRules.cell(null)).isEqualTo(""); }

    @Test void textWithACommaQuoteOrNewlineIsQuoted() {
        assertThat(ClinicReportRules.cell("A, B")).isEqualTo("\"A, B\"");
        assertThat(ClinicReportRules.cell("say \"hi\"")).isEqualTo("\"say \"\"hi\"\"\"");
        assertThat(ClinicReportRules.cell("a\nb")).isEqualTo("\"a\nb\"");
        assertThat(ClinicReportRules.cell("a\rb")).isEqualTo("\"a\rb\"");
    }

    @Test void plainTextIsLeftAlone() { assertThat(ClinicReportRules.cell("Discovery")).isEqualTo("Discovery"); }

    @Test void textThatLooksLikeAFormulaGetsAnApostrophe() {
        assertThat(ClinicReportRules.cell("=1+1")).isEqualTo("'=1+1");
        assertThat(ClinicReportRules.cell("+27 82")).isEqualTo("'+27 82");
        assertThat(ClinicReportRules.cell("-5")).isEqualTo("'-5");
        assertThat(ClinicReportRules.cell("@SUM(A1)")).isEqualTo("'@SUM(A1)");
        assertThat(ClinicReportRules.cell("\tx")).isEqualTo("'\tx");
        assertThat(ClinicReportRules.cell("\rx")).isEqualTo("\"'\rx\"");
    }

    @Test void aFormulaWithACommaIsGuardedAndQuoted() {
        assertThat(ClinicReportRules.cell("=A1,B1")).isEqualTo("\"'=A1,B1\"");
    }

    @Test void aNegativeAmountStaysANumber() {
        assertThat(ClinicReportRules.cell(new BigDecimal("-50"))).isEqualTo("-50.00");
    }

    @Test void csvHasAHeaderRowsCrlfAndAByteOrderMark() {
        var t = new ClinicReportRules.Table("k", "T", List.of("Scheme", "Amount"), List.of(row("A,B", new BigDecimal("1")), row("C", new BigDecimal("2.5"))), List.of());
        String csv = ClinicReportRules.csv(t);
        assertThat(csv.startsWith("\uFEFFScheme,Amount\r\n")).isTrue();
        assertThat(csv.endsWith("\"A,B\",1.00\r\nC,2.50\r\n")).isTrue();
    }

    @Test void headerTextIsGuardedToo() {
        var t = new ClinicReportRules.Table("k", "T", List.of("=bad"), List.of(), List.of());
        assertThat(ClinicReportRules.csv(t).contains("'=bad")).isTrue();
    }

    @Test void fileNameKeepsOnlySafeCharacters() {
        assertThat(ClinicReportRules.fileName("claim-outcomes", D1, D1.plusDays(30))).isEqualTo("clinic-claim-outcomes-2026-12-01-to-2026-12-31.csv");
        assertThat(ClinicReportRules.fileName("../x\"y", D1, D1)).isEqualTo("clinic-xy-2026-12-01-to-2026-12-01.csv");
        assertThat(ClinicReportRules.fileName("debtors", null, null)).isEqualTo("clinic-debtors.csv");
    }

    // ---- source scans: the queries and the wiring ----

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/clinic");

    private static String read(String rel) throws Exception { return Files.readString(MAIN.resolve(rel)); }

    @Test void everyReportStatementFiltersOnThePractice() throws Exception {
        String s = read("application/internal/ClinicReportSql.java");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("static final String (\\w+) = \"\"\"\n(.*?)\"\"\"", java.util.regex.Pattern.DOTALL).matcher(s);
        int n = 0;
        while (m.find()) {
            n++;
            String sql = m.group(2);
            // every table the statement reads is filtered by tenant_id: count FROM/JOIN of clinic tables against tenant_id filters
            int tables = 0, filters = 0;
            java.util.regex.Matcher t = java.util.regex.Pattern.compile("(?:FROM|JOIN)\\s+(clinic_\\w+)").matcher(sql);
            while (t.find()) tables++;
            java.util.regex.Matcher f = java.util.regex.Pattern.compile("tenant_id = \\?").matcher(sql);
            while (f.find()) filters++;
            assertThat(tables > 0).isTrue();
            assertThat(m.group(1) + " " + filters + "/" + tables).isEqualTo(m.group(1) + " " + tables + "/" + tables);
        }
        assertThat(n).isEqualTo(5);
    }

    @Test void noReportQueryReadsAPatientsNameOrContact() throws Exception {
        String s = read("application/internal/ClinicReportSql.java");
        for (String bad : new String[] {"first_name", "last_name", "id_number", "phone", "email", "diagnosis", "icd10", "chief_complaint", "member_number", "notes", "reason"})
            assertThat(bad + " " + s.contains(bad)).isEqualTo(bad + " false");
        assertThat(s.contains("FROM clinic_patients") && !s.contains("SELECT COUNT(*) FROM clinic_patients")).isFalse();
    }

    @Test void theServiceBindsEveryParameterInTheOrderTheQueryListsThem() throws Exception {
        String s = read("application/internal/ClinicReportService.java");
        assertThat(s.contains("f, e, t, f, e, t, f, e, t, f, e, t, f, e);")).isTrue();            // takings
        assertThat(s.contains("tenant.getValue(), Date.valueOf(from), Date.valueOf(to));")).isTrue(); // claim outcomes
        assertThat(s.contains("t, f, e, t, f, e, t);")).isTrue();                                  // activity
        assertThat(s.contains("Date.valueOf(asAt), t, t, t);")).isTrue();                          // debtors
        assertThat(s.contains("ClinicReportSql.NEW_PATIENTS, Long.class, t, f, e)")).isTrue();
    }

    @Test void takingsStatementTakesPaymentsReceivedAndNeverEditsAnything() throws Exception {
        String s = read("application/internal/ClinicReportSql.java").toUpperCase();
        for (String w : new String[] {"INSERT ", "UPDATE ", "DELETE ", "DROP ", "ALTER "}) assertThat(w + s.contains(w)).isEqualTo(w + false);
    }

    @Test void debtorsCountOnlyOpenClaimsAndUseNetPayments() throws Exception {
        String s = read("application/internal/ClinicReportSql.java");
        assertThat(s.contains("c.status IN ('SUBMITTED', 'ACCEPTED', 'PARTIAL')")).isTrue();
        assertThat(s.contains("FROM clinic_claim_net_payments")).isTrue();
    }

    @Test void theServiceKnowsFourReportsAndRefusesOthers() throws Exception {
        String s = read("application/internal/ClinicReportService.java");
        assertThat(s.contains("List.of(\"takings\", \"claim-outcomes\", \"activity\", \"debtors\")")).isTrue();
        assertThat(s.contains("!KEYS.contains(key)")).isTrue();
        assertThat(s.contains("ClinicReportRules.checkPeriod(from, to);")).isTrue();
        assertThat(s.contains("LocalDate.now(SAST)")).isTrue();
    }

    @Test void everyReportEndpointNeedsTheReportRight() throws Exception {
        String s = read("api/ClinicReportController.java");
        assertThat(s.split("@GetMapping", -1).length - 1).isEqualTo(3);
        assertThat(s.split("@PreAuthorize\\(\"hasAuthority\\('CLINIC_REPORT_READ'\\)\"\\)", -1).length - 1).isEqualTo(3);
        assertThat(s.contains("@RequestMapping(\"/api/v1/clinic/reports\")")).isTrue();
        assertThat(s.contains("TenantContext.getTenantIdAsObject()")).isTrue();
        assertThat(s.contains("text/csv") || s.contains("new MediaType(\"text\", \"csv\"")).isTrue();
    }

    @Test void theRightIsWiredToThePracticeManagerAndClinicAdministratorOnly() throws Exception {
        String s = read("application/internal/ClinicRoleTemplates.java");
        for (String role : new String[] {"PRACTICE_MANAGER", "CLINIC_ADMINISTRATOR", "AUDITOR", "BILLING_OFFICER", "DOCTOR", "RECEPTION"}) {
            int i = s.indexOf("t.put(\"" + role + "\"");
            int j = s.indexOf("t.put(", i + 5);
            if (j < 0) j = s.length();
            boolean has = s.substring(i, j).contains("P.CLINIC_REPORT_READ");
            boolean wanted = role.equals("PRACTICE_MANAGER") || role.equals("CLINIC_ADMINISTRATOR");
            assertThat(role + " " + has).isEqualTo(role + " " + wanted);
        }
    }

    @Test void theMigrationAddsTheRightOnceAndGrantsItOnlyToAdministratorTierRoles() throws Exception {
        String s = Files.readString(Path.of("src/main/resources/db/migration/V1500__clinic_report_permission.sql"));
        assertThat(s.contains("(gen_random_uuid(), 'CLINIC_REPORT_READ'")).isTrue();
        assertThat(s.contains("'clinic'")).isTrue();
        assertThat(s.contains("ON CONFLICT (name) DO NOTHING")).isTrue();
        assertThat(s.contains("WHERE old.name = 'CLINIC_PAYMENT_REVERSE'")).isTrue();
        assertThat(s.contains("WHERE NOT EXISTS")).isTrue();
        assertThat(s.contains("token_version = t.token_version + 1")).isTrue();
    }
}
