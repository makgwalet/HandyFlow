package za.co.handyflow.platform.hr.domain.model;

import za.co.handyflow.platform.shared.EncryptedValue;

import java.util.List;

/** Pure rules for finding and converting HR values that were saved before encryption was switched on. */
public final class DataProtectionRules {

    /**
     * One text column that holds an encrypted value. {@code editable} is false where the record is never edited once issued.
     * {@code nullable} is false where the column cannot be empty, so a blank value there is encrypted, not cleared.
     */
    public record Target(String table, String column, boolean editable, boolean nullable) {
        public String label() { return table + "." + column; }
    }

    public static final List<Target> TARGETS = List.of(
            new Target("hr_employees", "id_number", true, true),
            new Target("hr_employees", "tax_number", true, true),
            new Target("hr_employees", "passport_number", true, true),
            new Target("hr_employees", "bank_account_number", true, true),
            new Target("hr_employees", "race", true, true),
            new Target("hr_employees", "disability", true, false),
            new Target("hr_pay_run_payments", "account_number", true, false),
            new Target("hr_employee_relatives", "phone", true, true),
            new Target("hr_employee_relatives", "email", true, true),
            new Target("hr_employee_relatives", "address", true, true),
            new Target("hr_employee_relatives", "notes", true, true),
            new Target("hr_employee_drafts", "payload", true, false),
            new Target("hr_tax_certificates", "id_number", false, true),
            new Target("hr_tax_certificates", "tax_number", false, true),
            new Target("hr_tax_certificates", "passport_number", false, true));

    private DataProtectionRules() {}

    /** True for a stored value that holds something and has not been encrypted yet. */
    public static boolean needsEncrypting(String stored) {
        return stored != null && !stored.isBlank() && !EncryptedValue.isEncrypted(stored);
    }

    /** True for a stored value that is only blank space: it is cleared, not encrypted. */
    public static boolean isBlankLeftover(String stored) {
        return stored != null && stored.isBlank();
    }
}
