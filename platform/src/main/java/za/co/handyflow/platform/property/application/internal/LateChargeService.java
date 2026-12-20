package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.CommercialRules;
import za.co.handyflow.platform.property.domain.model.RentEngine;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.*;

/** Late payment interest and a flat late fee, worked out once a month on what is overdue (PR-10). Off until a rate or fee is set. */
@Service
@RequiredArgsConstructor
public class LateChargeService {

    private static final Set<String> CAPITAL = Set.of("RENT", "PARKING", "UTILITIES", "LEVY", "OPEX", "TURNOVER", "OTHER");

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;

    public record Settings(BigDecimal interestRatePercent, BigDecimal lateFee) {}
    public record Row(UUID leaseId, String lessee, String unit, BigDecimal overdue, BigDecimal interest, BigDecimal fee) {}
    public record Result(int year, int month, List<Row> rows, int posted) {}

    public Settings settings(TenantId t) {
        ledger.settings(t);   // makes sure the row exists
        return jdbc.queryForObject("SELECT late_interest_rate, late_fee FROM property_settings WHERE tenant_id = ?",
                (rs, i) -> new Settings(rs.getBigDecimal(1), rs.getBigDecimal(2)), t.getValue());
    }

    @Transactional
    public Settings save(TenantId t, Settings s) {
        if (s.interestRatePercent() != null && (s.interestRatePercent().signum() < 0 || s.interestRatePercent().compareTo(BigDecimal.valueOf(60)) > 0))
            throw new HandyFlowException("The interest rate is between 0 and 60 percent a year.", HttpStatus.BAD_REQUEST, "RATE");
        if (s.lateFee() != null && (s.lateFee().signum() < 0 || s.lateFee().compareTo(BigDecimal.valueOf(5000)) > 0))
            throw new HandyFlowException("The late fee is between R0 and R5,000.", HttpStatus.BAD_REQUEST, "FEE");
        ledger.settings(t);
        jdbc.update("UPDATE property_settings SET late_interest_rate = ?, late_fee = ?, updated_at = now() WHERE tenant_id = ?",
                s.interestRatePercent() != null && s.interestRatePercent().signum() == 0 ? null : s.interestRatePercent(),
                s.lateFee() != null && s.lateFee().signum() == 0 ? null : s.lateFee(), t.getValue());
        return settings(t);
    }

    /** What would be charged for a calendar month (to the end of it, or to today for the current month). Nothing is saved. */
    public Result preview(TenantId t, int year, int month, LocalDate today) {
        return compute(t, year, month, today, false);
    }

    @Transactional
    public Result run(TenantId t, int year, int month, LocalDate today, UUID user) {
        return compute(t, year, month, today, true, user);
    }

    private Result compute(TenantId t, int year, int month, LocalDate today, boolean post) { return compute(t, year, month, today, post, null); }

    private Result compute(TenantId t, int year, int month, LocalDate today, boolean post, UUID user) {
        YearMonth ym;
        try { ym = YearMonth.of(year, month); } catch (RuntimeException e) { throw new HandyFlowException("That month is not valid.", HttpStatus.BAD_REQUEST, "MONTH"); }
        if (ym.atDay(1).isAfter(today)) throw new HandyFlowException("That month has not started.", HttpStatus.BAD_REQUEST, "MONTH");
        Settings s = settings(t);
        if (s.interestRatePercent() == null && s.lateFee() == null) return new Result(year, month, List.of(), 0);
        int grace = ledger.settings(t).graceDays();
        LocalDate start = ym.atDay(1), end = ym.atEndOfMonth().isAfter(today) ? today : ym.atEndOfMonth();
        String label = ym.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + year;
        List<Row> rows = new ArrayList<>();
        int posted = 0;
        List<Object[]> leases = jdbc.query("""
                SELECT l.id, l.lessee_name, u.unit_number FROM leases l LEFT JOIN property_units u ON u.id = l.unit_id
                 WHERE l.tenant_id = ? AND l.status = 'ACTIVE' AND l.deleted_at IS NULL ORDER BY l.lessee_name""",
                (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)}, t.getValue());
        for (Object[] l : leases) {
            UUID leaseId = (UUID) l[0];
            List<RentEngine.Open> open = ledger.openCharges(t, leaseId).stream().filter(o -> CAPITAL.contains(o.chargeType())).toList();
            BigDecimal capital = open.stream().map(RentEngine.Open::owing).reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal overdue = BigDecimal.ZERO, interest = BigDecimal.ZERO;
            boolean any = false;
            for (RentEngine.Open o : open) {
                if (o.due().plusDays(grace + 1L).isAfter(end)) continue;
                any = true;
                overdue = overdue.add(o.owing());
            }
            // Interest follows part payments day by day, and also counts charges that were paid late within the month.
            if (s.interestRatePercent() != null) {
                java.util.Map<UUID, List<CommercialRules.Pay>> pays = new java.util.HashMap<>();
                jdbc.query("""
                        SELECT a.charge_id, r.tx_date, a.amount FROM lease_allocations a
                          JOIN lease_transactions c ON c.id = a.charge_id JOIN lease_transactions r ON r.id = a.receipt_id
                         WHERE c.lease_id = ? AND a.reversed = FALSE AND r.reversed = FALSE""",
                        rs -> { pays.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new CommercialRules.Pay(rs.getDate(2).toLocalDate(), rs.getBigDecimal(3))); }, leaseId);
                List<Object[]> charges = jdbc.query("""
                        SELECT id, due_date, amount FROM lease_transactions
                         WHERE lease_id = ? AND tx_type = 'CHARGE' AND reversed = FALSE AND due_date IS NOT NULL AND due_date <= ? AND charge_type IN ('RENT','OPEX','TURNOVER','PARKING','UTILITIES','LEVY','OTHER')""",
                        (rs, i) -> new Object[]{rs.getObject(1, UUID.class), rs.getDate(2).toLocalDate(), rs.getBigDecimal(3)}, leaseId, java.sql.Date.valueOf(end));
                for (Object[] c : charges) {
                    BigDecimal part = CommercialRules.interestOnCharge((BigDecimal) c[2], (LocalDate) c[1], grace, pays.getOrDefault((UUID) c[0], List.of()), s.interestRatePercent(), start, end);
                    if (part.signum() > 0) { interest = interest.add(part); any = true; }
                }
            }
            if (!any) continue;
            BigDecimal already = jdbc.queryForObject("""
                    SELECT COALESCE(SUM(amount_excl), 0) FROM lease_transactions WHERE lease_id = ? AND tx_type = 'CHARGE' AND reversed = FALSE AND charge_type IN ('INTEREST','LATE_FEE')""",
                    BigDecimal.class, leaseId);
            BigDecimal[] c = CommercialRules.lateCharges(interest, s.lateFee(), true, CommercialRules.roomUnderDuplum(capital, already));
            if (c[0].signum() <= 0 && c[1].signum() <= 0) continue;
            rows.add(new Row(leaseId, (String) l[1], (String) l[2], RentEngine.money(overdue), c[0], c[1]));
            if (post) {
                LedgerService.LeaseRow lr = ledger.lease(t, leaseId);
                if (c[0].signum() > 0 && ledger.postCharge(t, lr, "INTEREST", "Interest on overdue amounts " + label, year, month, end, c[0], "EXEMPT", null, user, null) != null) posted++;
                if (c[1].signum() > 0 && ledger.postCharge(t, lr, "LATE_FEE", "Late payment fee " + label, year, month, end, c[1], "EXEMPT", null, user, null) != null) posted++;
            }
        }
        return new Result(year, month, rows, posted);
    }
}
