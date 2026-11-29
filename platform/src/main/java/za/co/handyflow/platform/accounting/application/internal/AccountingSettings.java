package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accounting.domain.rules.FinancialYearRules;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** The company's accounting settings (audit finding 1.5): which month the financial year starts in, and the go-live date. */
@Component
@RequiredArgsConstructor
public class AccountingSettings {

    private final JdbcTemplate jdbc;

    /** The month the financial year starts in; January when nothing has been set. */
    public int financialYearStartMonth(TenantId tenantId) {
        List<Integer> rows = jdbc.queryForList(
                "SELECT financial_year_start_month FROM acc_settings WHERE tenant_id = ?", Integer.class, tenantId.getValue());
        return rows.isEmpty() ? FinancialYearRules.DEFAULT_START_MONTH : rows.get(0);
    }

    /** The first day of the financial year that {@code date} falls in, for this company. */
    public LocalDate financialYearStart(TenantId tenantId, LocalDate date) {
        return FinancialYearRules.startOf(date, financialYearStartMonth(tenantId));
    }

    public LocalDate goLiveDate(TenantId tenantId) {
        List<Date> rows = jdbc.queryForList(
                "SELECT go_live_date FROM acc_settings WHERE tenant_id = ? AND go_live_date IS NOT NULL", Date.class, tenantId.getValue());
        return rows.isEmpty() ? null : rows.get(0).toLocalDate();
    }

    public void setFinancialYearStartMonth(TenantId tenantId, int month, UUID userId) {
        String problem = FinancialYearRules.monthProblem(month);
        if (problem != null) throw new IllegalArgumentException(problem);
        jdbc.update("""
                INSERT INTO acc_settings (tenant_id, financial_year_start_month, updated_at, updated_by)
                VALUES (?, ?, NOW(), ?)
                ON CONFLICT (tenant_id) DO UPDATE SET financial_year_start_month = EXCLUDED.financial_year_start_month,
                    updated_at = NOW(), updated_by = EXCLUDED.updated_by""", tenantId.getValue(), month, userId);
    }

    public void setGoLiveDate(TenantId tenantId, LocalDate goLive, UUID userId) {
        jdbc.update("""
                INSERT INTO acc_settings (tenant_id, go_live_date, updated_at, updated_by)
                VALUES (?, ?, NOW(), ?)
                ON CONFLICT (tenant_id) DO UPDATE SET go_live_date = EXCLUDED.go_live_date,
                    updated_at = NOW(), updated_by = EXCLUDED.updated_by""", tenantId.getValue(), Date.valueOf(goLive), userId);
    }
}
