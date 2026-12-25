package za.co.handyflow.platform.clinic.application.internal;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import za.co.handyflow.platform.clinic.application.internal.ClinicReportRules.Table;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The practice reports (patch 1003): takings, claim outcomes, practice activity and debtors by scheme. Each is a table of totals for
 * a period the person chooses. Figures come straight from what is recorded; nothing is estimated, no patient is named, and no
 * clinical judgement is made. Reading only: nothing here changes a record.
 */
@Service
public class ClinicReportService {

    public static final List<String> KEYS = List.of("takings", "claim-outcomes", "activity", "debtors");

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    private final JdbcTemplate jdbc;

    public ClinicReportService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public Table report(TenantId tenant, String key, LocalDate from, LocalDate to) {
        if (key == null || !KEYS.contains(key)) throw new IllegalArgumentException("Choose one of the reports: " + String.join(", ", KEYS) + ".");
        if ("debtors".equals(key)) return debtors(tenant, LocalDate.now(SAST));
        ClinicReportRules.checkPeriod(from, to);
        return switch (key) {
            case "takings" -> takings(tenant, from, to);
            case "claim-outcomes" -> claimOutcomes(tenant, from, to);
            default -> activity(tenant, from, to);
        };
    }

    private Table takings(TenantId tenant, LocalDate from, LocalDate to) {
        UUID t = tenant.getValue();
        Date f = Date.valueOf(from), e = Date.valueOf(to);
        List<List<Object>> rows = jdbc.query(ClinicReportSql.TAKINGS,
                (rs, i) -> List.<Object>of(rs.getDate(1).toLocalDate().toString(), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4),
                        rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7)),
                f, e, t, f, e, t, f, e, t, f, e, t, f, e);
        return new Table("takings", "Takings " + from + " to " + to,
                List.of("Day", "Cash", "Card", "EFT", "Scheme payments", "Payments reversed", "Handed back to patients"),
                ClinicReportRules.withTotal(rows, 7, 1),
                List.of("Patient payments are grouped by the day they were recorded; scheme payments by the day received; reversals and refunds by the day they were done.",
                        "Reversed payments are shown as their own column and are not taken off the other columns."));
    }

    private Table claimOutcomes(TenantId tenant, LocalDate from, LocalDate to) {
        List<List<Object>> rows = jdbc.query(ClinicReportSql.CLAIM_OUTCOMES,
                (rs, i) -> List.<Object>of(rs.getString(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6), rs.getLong(7), rs.getLong(8), rs.getBigDecimal(9)),
                tenant.getValue(), Date.valueOf(from), Date.valueOf(to));
        return new Table("claim-outcomes", "Claim outcomes " + from + " to " + to,
                List.of("Scheme", "Submitted", "Awaiting", "Accepted", "Part paid", "Paid", "Rejected", "Voided", "Scheme portion"),
                ClinicReportRules.withTotal(rows, 9, 1),
                List.of("Counts the claims submitted in the period and where each stands today.",
                        "Claims never submitted (drafts) are left out."));
    }

    private Table activity(TenantId tenant, LocalDate from, LocalDate to) {
        UUID t = tenant.getValue();
        Date f = Date.valueOf(from), e = Date.valueOf(to);
        List<List<Object>> rows = jdbc.query(ClinicReportSql.ACTIVITY,
                (rs, i) -> List.<Object>of(rs.getString(1), rs.getLong(2), rs.getLong(3), rs.getLong(4), rs.getLong(5), rs.getLong(6)),
                t, f, e, t, f, e, t);
        Long fresh = jdbc.queryForObject(ClinicReportSql.NEW_PATIENTS, Long.class, t, f, e);
        List<String> notes = new ArrayList<>(List.of(
                "Booked counts every appointment on the calendar in the period that was not deleted. Missed counts no-shows and patients not seen.",
                "Visits signed counts consultations signed in the period; it says nothing about their content.",
                "New patients registered in the period: " + (fresh == null ? 0 : fresh) + "."));
        return new Table("activity", "Practice activity " + from + " to " + to,
                List.of("Practitioner", "Booked", "Completed", "Cancelled", "Missed", "Visits signed"),
                ClinicReportRules.withTotal(rows, 6, 1), notes);
    }

    private Table debtors(TenantId tenant, LocalDate asAt) {
        UUID t = tenant.getValue();
        List<List<Object>> rows = jdbc.query(ClinicReportSql.DEBTORS,
                (rs, i) -> List.<Object>of(rs.getString(1), rs.getLong(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6),
                        rs.getBigDecimal(7), rs.getInt(8)),
                Date.valueOf(asAt), t, t, t);
        List<List<Object>> out = ClinicReportRules.withTotal(rows, 8, 1);
        if (!rows.isEmpty()) {
            // Oldest-days is not a sum: show the longest wait across all schemes on the total row.
            int oldest = rows.stream().mapToInt(r -> (Integer) r.get(7)).max().orElse(0);
            List<Object> last = new ArrayList<>(out.get(out.size() - 1));
            last.set(7, oldest);
            out.set(out.size() - 1, last);
        }
        return new Table("debtors", "Debtors by scheme as at " + asAt,
                List.of("Scheme", "Open claims", "Scheme portion", "Paid", "Written off", "Credited", "Still owed", "Oldest (days)"),
                out,
                List.of("Open claims are those submitted, accepted or part paid. Paid is net of reversed scheme payments.",
                        "Oldest is the number of days since the oldest open claim was submitted. It is always as at today."));
    }
}
