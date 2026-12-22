package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RetentionRulesTest {

    private static final LocalDate LEFT = LocalDate.of(2020, 1, 31);

    @Test
    void periodIsAtLeastFiveYears() {
        assertThat(RetentionRules.yearsProblem(null)).isNotNull();
        assertThat(RetentionRules.yearsProblem(4)).isNotNull();
        assertThat(RetentionRules.yearsProblem(5)).isNull();
        assertThat(RetentionRules.yearsProblem(50)).isNull();
        assertThat(RetentionRules.yearsProblem(51)).isNotNull();
    }

    @Test
    void aReasonIsRequired() {
        assertThat(RetentionRules.reasonProblem(null)).isNotNull();
        assertThat(RetentionRules.reasonProblem("  ab ")).isNotNull();
        assertThat(RetentionRules.reasonProblem("Adviser advised 7 years")).isNull();
    }

    @Test
    void nobodyIsAnonymisedBeforeTheCompanyChoosesAPeriod() {
        assertThat(RetentionRules.anonymiseProblem("TERMINATED", LEFT, null, LocalDate.of(2040, 1, 1), false)).contains("Set a retention period");
    }

    @Test
    void onlyLeaversWhosePeriodHasRunOutCanBeAnonymised() {
        LocalDate due = LocalDate.of(2025, 1, 31);
        assertThat(RetentionRules.eligibleFrom(LEFT, 5)).isEqualTo(due);
        assertThat(RetentionRules.eligibleFrom(null, 5)).isNull();
        assertThat(RetentionRules.eligibleFrom(LEFT, null)).isNull();
        assertThat(RetentionRules.anonymiseProblem("TERMINATED", LEFT, 5, due.minusDays(1), false)).contains("kept until 2025-01-31");
        assertThat(RetentionRules.anonymiseProblem("TERMINATED", LEFT, 5, due, false)).isNull();
        assertThat(RetentionRules.anonymiseProblem("ACTIVE", LEFT, 5, due.plusYears(9), false)).contains("has left");
        assertThat(RetentionRules.anonymiseProblem("SUSPENDED", LEFT, 5, due.plusYears(9), false)).contains("has left");
        assertThat(RetentionRules.anonymiseProblem("TERMINATED", null, 5, due, false)).contains("last day");
        assertThat(RetentionRules.anonymiseProblem("TERMINATED", LEFT, 5, due.plusYears(1), true)).contains("already");
    }

    @Test
    void protectedValuesAreFoundAndBlanksAreNotEncrypted() {
        assertThat(DataProtectionRules.needsEncrypting("8605140123082")).isTrue();
        assertThat(DataProtectionRules.needsEncrypting("enc1:abc")).isFalse();
        assertThat(DataProtectionRules.needsEncrypting(null)).isFalse();
        assertThat(DataProtectionRules.needsEncrypting("  ")).isFalse();
        assertThat(DataProtectionRules.isBlankLeftover(" ")).isTrue();
        assertThat(DataProtectionRules.isBlankLeftover("x")).isFalse();
    }

    @Test
    void issuedTaxCertificatesAreNeverEditedByTheBackfill() {
        for (DataProtectionRules.Target t : DataProtectionRules.TARGETS) {
            assertThat(t.editable()).as(t.label()).isEqualTo(!t.table().equals("hr_tax_certificates"));
        }
        long distinct = DataProtectionRules.TARGETS.stream().map(DataProtectionRules.Target::label).distinct().count();
        assertThat(distinct).isEqualTo((long) DataProtectionRules.TARGETS.size());
    }

    @Test
    void everySensitiveColumnIsOnTheList() {
        List<String> labels = DataProtectionRules.TARGETS.stream().map(DataProtectionRules.Target::label).toList();
        for (String expected : List.of("hr_employees.id_number", "hr_employees.tax_number", "hr_employees.passport_number", "hr_employees.bank_account_number",
                "hr_employees.race", "hr_employees.disability", "hr_pay_run_payments.account_number", "hr_employee_relatives.phone", "hr_employee_relatives.email",
                "hr_employee_relatives.address", "hr_employee_relatives.notes", "hr_employee_drafts.payload", "hr_tax_certificates.id_number",
                "hr_tax_certificates.tax_number", "hr_tax_certificates.passport_number")) {
            assertThat(labels.contains(expected)).as(expected).isTrue();
        }
    }

    @Test
    void theAccountInsideAChangeRequestGoesThroughTheCodecAndNothingElseDoes() {
        Map<String, String> v = new LinkedHashMap<>();
        v.put(EmployeeChangeRules.BANK_NAME, "FNB");
        v.put(EmployeeChangeRules.ACCOUNT, "123456789");
        Map<String, String> sealed = EmployeeChangeRules.withAccount(v, s -> "enc1:" + s);
        assertThat(sealed.get(EmployeeChangeRules.ACCOUNT)).isEqualTo("enc1:123456789");
        assertThat(sealed.get(EmployeeChangeRules.BANK_NAME)).isEqualTo("FNB");
        assertThat(v.get(EmployeeChangeRules.ACCOUNT)).isEqualTo("123456789");
        assertThat(EmployeeChangeRules.withAccount(sealed, s -> s.substring(5)).get(EmployeeChangeRules.ACCOUNT)).isEqualTo("123456789");
        assertThat(EmployeeChangeRules.withAccount(null, s -> s)).isNull();
        Map<String, String> pay = new LinkedHashMap<>();
        pay.put("grossSalary", "1000");
        assertThat(EmployeeChangeRules.withAccount(pay, s -> "X")).isEqualTo(pay);
    }
}
