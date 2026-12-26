package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.RetentionRules;
import za.co.handyflow.platform.hr.dto.DataProtectionDtos;
import za.co.handyflow.platform.shared.BusinessTime;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * How long a company keeps the identity details of people who have left, and the manual step that anonymises one of them.
 * A company with no period set anonymises nobody. Anonymising never touches payslips, pay runs or issued tax certificates: those are tax
 * records. It blanks who the person was (ID, tax, passport, bank, contact details, relatives), keeps the employee number and dates, and is
 * written to the employee's audit trail without any of the values.
 */
@Service("hrRetentionService")
@RequiredArgsConstructor
public class RetentionService {

    static final int LEAVERS_SHOWN = 200;

    private final JdbcTemplate jdbc;
    private final EmployeeAuditService audit;

    @Transactional(readOnly = true)
    public Integer years(TenantId tenantId) {
        List<Integer> rows = jdbc.query("SELECT retention_years FROM hr_retention_settings WHERE tenant_id = ?",
                (rs, n) -> rs.getInt(1), tenantId.getValue());
        return rows.isEmpty() ? null : rows.get(0);
    }

    @Transactional(readOnly = true)
    public DataProtectionDtos.RetentionView view(TenantId tenantId) {
        Integer years = years(tenantId);
        java.time.Instant setAt = years == null ? null : jdbc.query("SELECT set_at FROM hr_retention_settings WHERE tenant_id = ?",
                (rs, n) -> rs.getTimestamp(1).toInstant(), tenantId.getValue()).stream().findFirst().orElse(null);
        List<DataProtectionDtos.Leaver> leavers = new ArrayList<>();
        if (years != null) {
            LocalDate today = BusinessTime.sastToday();
            jdbc.query("""
                    SELECT id, employee_number, first_name, last_name, end_date FROM hr_employees
                    WHERE tenant_id = ? AND deleted_at IS NULL AND status = 'TERMINATED' AND end_date IS NOT NULL AND anonymised_at IS NULL
                    ORDER BY end_date LIMIT ?""", rs -> {
                LocalDate end = rs.getDate("end_date").toLocalDate();
                LocalDate from = RetentionRules.eligibleFrom(end, years);
                leavers.add(new DataProtectionDtos.Leaver(rs.getObject("id", UUID.class), rs.getString("employee_number"),
                        (rs.getString("first_name") + " " + rs.getString("last_name")).trim(), end, from, !today.isBefore(from), false));
            }, tenantId.getValue(), LEAVERS_SHOWN);
        }
        return new DataProtectionDtos.RetentionView(new DataProtectionDtos.Retention(years, setAt, RetentionRules.MIN_YEARS), leavers);
    }

    /** Sets the period, or switches retention off when {@code years} is null. Every change is kept with who and why. */
    @Transactional
    public DataProtectionDtos.RetentionView set(TenantId tenantId, Integer years, String reason, UUID actor) {
        if (years != null) {
            String p = RetentionRules.yearsProblem(years);
            if (p != null) throw new IllegalArgumentException(p);
        }
        String r = RetentionRules.reasonProblem(reason);
        if (r != null) throw new IllegalArgumentException(r);
        if (actor == null) throw new org.springframework.security.access.AccessDeniedException("Your user could not be identified, so this change cannot be recorded.");

        Integer before = years(tenantId);
        if (years == null) {
            jdbc.update("DELETE FROM hr_retention_settings WHERE tenant_id = ?", tenantId.getValue());
        } else {
            jdbc.update("""
                    INSERT INTO hr_retention_settings (tenant_id, retention_years, set_by, set_at) VALUES (?, ?, ?, NOW())
                    ON CONFLICT (tenant_id) DO UPDATE SET retention_years = EXCLUDED.retention_years, set_by = EXCLUDED.set_by, set_at = NOW()""",
                    tenantId.getValue(), years, actor);
        }
        jdbc.update("INSERT INTO hr_retention_history (tenant_id, old_years, new_years, reason, set_by) VALUES (?, ?, ?, ?, ?)",
                tenantId.getValue(), before, years, reason.trim(), actor);
        return view(tenantId);
    }

    /** Anonymises one leaver whose retention period has run out. */
    @Transactional
    public DataProtectionDtos.RetentionView anonymise(TenantId tenantId, UUID employeeId, UUID actor) {
        if (actor == null) throw new org.springframework.security.access.AccessDeniedException("Your user could not be identified, so this step cannot be recorded.");
        UUID t = tenantId.getValue();
        var rows = jdbc.queryForList("SELECT status, end_date, anonymised_at FROM hr_employees WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", employeeId, t);
        if (rows.isEmpty()) throw new IllegalArgumentException("Employee not found.");
        var row = rows.get(0);
        LocalDate end = row.get("end_date") == null ? null : ((java.sql.Date) row.get("end_date")).toLocalDate();
        String problem = RetentionRules.anonymiseProblem((String) row.get("status"), end, years(tenantId), BusinessTime.sastToday(), row.get("anonymised_at") != null);
        if (problem != null) throw new IllegalArgumentException(problem);

        jdbc.update("""
                UPDATE hr_employees SET first_name = ?, last_name = ?, id_number = NULL, id_number_hash = NULL, tax_number = NULL,
                    passport_number = NULL, passport_country = NULL, passport_expiry = NULL,
                    work_permit_type = NULL, work_permit_number = NULL, work_permit_expiry = NULL,
                    date_of_birth = NULL, gender = NULL, race = NULL, disability = 'false', email = NULL, phone = NULL, address = NULL,
                    bank_name = NULL, bank_account_number = NULL, bank_branch_code = NULL,
                    emergency_contact_name = NULL, emergency_contact_phone = NULL, emergency_contact_relation = NULL, notes = NULL,
                    anonymised_at = NOW(), anonymised_by = ?, updated_at = NOW()
                WHERE id = ? AND tenant_id = ? AND anonymised_at IS NULL""",
                RetentionRules.FIRST_NAME, RetentionRules.LAST_NAME, actor, employeeId, t);
        jdbc.update("""
                UPDATE hr_employee_relatives SET full_name = 'Removed', phone = NULL, email = NULL, address = NULL, date_of_birth = NULL, notes = NULL,
                    removed_at = COALESCE(removed_at, NOW()), removed_by = COALESCE(removed_by, ?), updated_at = NOW()
                WHERE tenant_id = ? AND employee_id = ?""", actor, t, employeeId);
        // Bank details kept inside bank change requests and bank payment lines go too. Pay figures, dates and references stay.
        jdbc.update("""
                UPDATE hr_employee_changes SET old_values = old_values - 'bankName' - 'bankAccountNumber' - 'bankBranchCode',
                    new_values = new_values - 'bankName' - 'bankAccountNumber' - 'bankBranchCode'
                WHERE tenant_id = ? AND employee_id = ? AND change_type = 'BANK_DETAILS'""", t, employeeId);
        jdbc.update("""
                UPDATE hr_pay_run_payments SET beneficiary_name = 'Former Employee', bank_name = NULL, branch_code = 'removed', account_number = 'removed'
                WHERE tenant_id = ? AND employee_id = ?""", t, employeeId);
        audit.record(tenantId, employeeId, "ANONYMISED", "Identity details removed after the company's retention period", actor);
        return view(tenantId);
    }
}
