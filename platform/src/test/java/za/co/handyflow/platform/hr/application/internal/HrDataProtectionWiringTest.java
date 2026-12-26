package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.hr.domain.model.DataProtectionRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Encryption and retention are wired the way audit 2.7 needs, checked on the source text (no Spring or database needed). */
class HrDataProtectionWiringTest {

    private static final Path HR = Path.of("src/main/java/za/co/handyflow/platform/hr");
    private static final Map<String, String> ENTITY = Map.of(
            "hr_employees", "HrEmployee", "hr_pay_run_payments", "HrPayRunPayment", "hr_employee_relatives", "HrEmployeeRelative",
            "hr_tax_certificates", "HrTaxCertificate", "hr_employee_drafts", "HrEmployeeDraft");

    private static String read(String relative) throws IOException {
        return Files.readString(HR.resolve(relative));
    }

    private static String migration() throws IOException {
        return Files.readString(Path.of("src/main/resources/db/migration/V1453__hr_data_protection.sql"));
    }

    private static String camel(String column) {
        StringBuilder b = new StringBuilder();
        boolean up = false;
        for (char c : column.toCharArray()) {
            if (c == '_') { up = true; continue; }
            b.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        return b.toString();
    }

    @Test
    void everyListedColumnIsEncryptedOnItsEntity() throws IOException {
        for (DataProtectionRules.Target t : DataProtectionRules.TARGETS) {
            List<String> lines = read("domain/model/" + ENTITY.get(t.table()) + ".java").lines().toList();
            int at = -1;
            for (int i = 0; i < lines.size(); i++) {
                String l = lines.get(i);
                if (l.contains("@Column(name = \"" + t.column() + "\")") || l.matches("\\s+(String|Boolean) " + camel(t.column()) + ";")) { at = i; break; }
            }
            assertThat(at >= 1).as(t.label() + " found").isTrue();
            String previous = lines.get(at - 1).trim();
            String expected = t.column().equals("disability") ? "EncryptedBooleanConverter" : "EncryptedStringConverter";
            assertThat(previous.startsWith("@Convert(converter = za.co.handyflow.platform.shared." + expected)).as(t.label() + " converter").isTrue();
        }
    }

    @Test
    void theMigrationMakesRoomForEveryEncryptedColumn() throws IOException {
        String m = migration().replaceAll("\\s+", " ");
        for (DataProtectionRules.Target t : DataProtectionRules.TARGETS) {
            if (t.column().equals("disability") || t.column().equals("payload")) continue;
            assertThat(m).as(t.label()).contains("ALTER TABLE " + t.table() + " ALTER COLUMN " + t.column() + " TYPE TEXT");
        }
        assertThat(m).contains("ALTER COLUMN disability TYPE TEXT").contains("DROP CONSTRAINT");
        assertThat(m).contains("DROP INDEX IF EXISTS idx_hr_employees_id_number").contains("id_number_hash");
        assertThat(m).contains("retention_years >= 5").contains("BEFORE UPDATE OR DELETE ON hr_retention_history");
        // The migration encrypts nothing itself: no key is available to it.
        assertThat(m.contains("UPDATE hr_employees")).isFalse();
    }

    @Test
    void duplicateIdsAreFoundByTheKeyedHash() throws IOException {
        String repo = read("domain/repository/HrEmployeeRepository.java");
        assertThat(repo).contains("e.idNumberHash = :idHash").contains("default long countByIdNumber(").contains("HrEmployee.idNumberHash(idNumber)");
        assertThat(repo.contains("e.idNumber = :idNumber")).isFalse();
        String e = read("domain/model/HrEmployee.java");
        assertThat(e).contains("@PrePersist @PreUpdate").contains("this.idNumberHash = idNumberHash(this.idNumber);").contains("blankToNull(this.bankAccountNumber)");
    }

    @Test
    void reportsReadEncryptedRaceAndDisability() throws IOException {
        String r = read("application/internal/ReportService.java");
        assertThat(r).contains("EncryptedStringConverter.decode(s(r, \"race\"))").contains("EncryptedBooleanConverter.read(r.get(\"disability\"))");
    }

    @Test
    void bankChangeRequestsKeepTheAccountEncrypted() throws IOException {
        String c = read("domain/model/HrEmployeeChange.java");
        assertThat(c).contains("EncryptedStringConverter::encode").contains("EncryptedStringConverter::decode").contains("public Map<String, String> getOldValues()");
    }

    @Test
    void theBackfillNeverTouchesIssuedCertificatesAndLogsOnlyCounts() throws IOException {
        String s = read("application/internal/HrDataProtectionService.java");
        assertThat(s).contains("if (!t.editable()) continue;");
        assertThat(s).contains("log.info(\"HR data protection: encrypted={} cleared={} hashed={} changeRequests={} more={}\"");
        assertThat(s.contains("log.warn") || s.contains("log.error") || s.contains("log.debug")).isFalse();
        assertThat(s.contains("UPDATE hr_tax_certificates")).isFalse();
    }

    @Test
    void anonymisingChecksTheRuleFirstAndLeavesTaxRecordsAlone() throws IOException {
        String s = read("application/internal/RetentionService.java");
        assertThat(s.indexOf("RetentionRules.anonymiseProblem(") < s.indexOf("UPDATE hr_employees SET first_name")).isTrue();
        for (String tax : List.of("hr_payslips", "hr_pay_runs", "hr_tax_certificate", "hr_emp201")) {
            assertThat(s.contains(tax)).as(tax).isFalse();
        }
        assertThat(s).contains("RetentionRules.yearsProblem(years)").contains("RetentionRules.reasonProblem(reason)");
        assertThat(s).contains("audit.record(tenantId, employeeId, \"ANONYMISED\"").contains("anonymised_at IS NULL");
        assertThat(s).contains("INSERT INTO hr_retention_history");
    }

    @Test
    void whoMayDoWhat() throws IOException {
        String c = read("api/RetentionController.java");
        assertThat(c).contains("canConfigure(authentication)").contains("hasAuthority('HR_MANAGE') and hasAuthority('HR_SENSITIVE_READ')");
        assertThat(read("api/DataProtectionAdminController.java")).contains("@PreAuthorize(\"hasAuthority('ADMIN_SYSTEM_MANAGE')\")");
    }
}
