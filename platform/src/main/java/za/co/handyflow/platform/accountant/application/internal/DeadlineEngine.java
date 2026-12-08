package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accountant.domain.model.AccClient;
import za.co.handyflow.platform.accountant.domain.model.TaxDeadline;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * SA SARS deadline engine: reads the client and the holiday table, the rules live in
 * {@link DeadlineRules} (pure, unit-tested). Old notes below are superseded by that class.
 *
 * Rules implemented (see DeadlineRules for the current ones):
 *   EMP201  — 7th of each month (eFiling); if weekend/PH → prior business day
 *   VAT201  — Category A: 25th of month after period-end (bi-monthly: Feb/Apr/Jun/Aug/Oct/Dec)
 *             Category B: 25th of month after period-end (bi-monthly: Jan/Mar/May/Jul/Sep/Nov)
 *             Category C: 25th of following month (monthly)
 *             Category E: 25th of month following year-end (annual)
 *   ITR14   — 12 months after financial year-end
 *   ITR12   — Individual: 23 Jan following tax year (eFiling Oct–Jan)
 *   IRP6    — P1: 6 months after year-end; P2: at year-end; P3: 6 months after YE
 *   EMP501  — 31 May (reconciliation year always ends 28 Feb)
 *   CIPC    — Anniversary of registration date
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DeadlineEngine {

    private final JdbcTemplate jdbc;

    public List<TaxDeadline> generateForClient(AccClient client, int year) {
        UUID tenantId = client.getTenantId().getValue();
        UUID clientId = client.getId();
        DeadlineRules.Profile profile = new DeadlineRules.Profile(client.getEntityType(),
                client.getVatCategory(), client.getYearEndMonth(),
                client.isPayeRegistered(), client.isProvisionalTaxpayer());
        // One query for the years we need, not one per date.
        java.util.Set<LocalDate> holidays = new java.util.HashSet<>(jdbc.queryForList(
                "SELECT holiday_date FROM acc_public_holidays WHERE holiday_date BETWEEN ? AND ?",
                LocalDate.class, LocalDate.of(year - 1, 1, 1), LocalDate.of(year + 2, 12, 31)));
        java.util.Map<String, LocalDate> seasons = new java.util.HashMap<>();
        jdbc.query("SELECT filing_type, closes_on FROM acc_filing_season_dates WHERE tax_year = ?",
                rs -> { seasons.put(rs.getString(1), rs.getDate(2).toLocalDate()); }, year);
        DeadlineSettings settings = approvedSettings(tenantId);
        List<TaxDeadline> deadlines = new ArrayList<>();
        for (DeadlineRules.Due d : DeadlineRules.forClient(profile, year, holidays::contains, seasons, settings)) {
            deadlines.add(TaxDeadline.create(tenantId, clientId, d.type(), d.periodYear(),
                    d.periodMonth(), d.raw(), d.adjusted()));
        }
        log.info("Generated {} deadlines for client={} year={}", deadlines.size(), clientId, year);
        return deadlines;
    }

    /** The practice's approved DEADLINES rule set in force today; the built-in defaults when there is none or it cannot be read. */
    DeadlineSettings approvedSettings(UUID tenantId) {
        List<String> rows = jdbc.queryForList("""
                SELECT content FROM acc_tax_rule_sets
                 WHERE tenant_id = ? AND rule_key = 'DEADLINES' AND status = 'APPROVED' AND effective_from <= CURRENT_DATE
                 ORDER BY effective_from DESC, version DESC LIMIT 1""", String.class, tenantId);
        if (rows.isEmpty()) return DeadlineSettings.DEFAULT;
        DeadlineSettings.Result r = DeadlineSettings.parse(rows.get(0));
        if (r.settings() == null) {
            log.warn("Approved DEADLINES rule set for tenant {} is not in the settings format ({}); using the defaults", tenantId, r.problem());
            return DeadlineSettings.DEFAULT;
        }
        return r.settings();
    }

    /**
     * Adjusts a date to the prior business day if it falls on a weekend or SA public holiday.
     * EMP201 rule: "if the 7th falls on a weekend or public holiday, the return is due on
     * the last business day before the 7th" — same principle applies to VAT201.
     */
    LocalDate adjustForBusinessDay(LocalDate date) {
        LocalDate adjusted = date;
        while (isWeekend(adjusted) || isPublicHoliday(adjusted)) {
            adjusted = adjusted.minusDays(1);
        }
        return adjusted;
    }

    private boolean isWeekend(LocalDate date) {
        return date.getDayOfWeek() == DayOfWeek.SATURDAY
                || date.getDayOfWeek() == DayOfWeek.SUNDAY;
    }

    private boolean isPublicHoliday(LocalDate date) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM acc_public_holidays WHERE holiday_date = ?",
                Integer.class, date);
        return count != null && count > 0;
    }

    private LocalDate localDateOfYearEnd(int year, int yearEndMonth) {
        // Last day of the year-end month
        return LocalDate.of(year, yearEndMonth, 1).withDayOfMonth(
                LocalDate.of(year, yearEndMonth, 1).lengthOfMonth());
    }

    private UUID uuid(Object o) { return (UUID) o; }
}
