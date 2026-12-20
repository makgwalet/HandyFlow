package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.CommercialRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Commercial lease terms, turnover rent and the yearly operating cost reconciliation (PR-10). */
@Service
@RequiredArgsConstructor
public class CommercialLeaseService {

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;

    public record Terms(String leaseType, BigDecimal opexSharePercent, BigDecimal turnoverRentPercent) {}
    public record TurnoverMonth(int month, BigDecimal turnover) {}
    public record TurnoverView(int year, BigDecimal percent, List<TurnoverMonth> months, BigDecimal totalTurnover, BigDecimal baseRentCharged, BigDecimal topUp, boolean posted) {}
    public record OpexView(int year, BigDecimal sharePercent, BigDecimal actualCosts, BigDecimal billed, BigDecimal trueUp, boolean posted, String message) {}

    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }

    private void lease(TenantId t, UUID id) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM leases WHERE id = ? AND tenant_id = ?", Integer.class, id, t.getValue());
        if (n == null || n == 0) throw new ResourceNotFoundException("Lease", id.toString());
    }

    public Terms terms(TenantId t, UUID leaseId) {
        lease(t, leaseId);
        return jdbc.queryForObject("SELECT lease_type, opex_share_pct, turnover_rent_pct FROM leases WHERE id = ?",
                (rs, i) -> new Terms(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3)), leaseId);
    }

    @Transactional
    public Terms setTerms(TenantId t, UUID leaseId, Terms r) {
        lease(t, leaseId);
        String type = r.leaseType() == null ? "RESIDENTIAL" : r.leaseType().trim().toUpperCase();
        if (!type.equals("RESIDENTIAL") && !type.equals("COMMERCIAL")) throw bad("Lease type is RESIDENTIAL or COMMERCIAL.", "TYPE");
        if (type.equals("RESIDENTIAL") && (r.opexSharePercent() != null || r.turnoverRentPercent() != null)) throw bad("Operating cost share and turnover rent are for commercial leases.", "TYPE");
        for (BigDecimal p : new BigDecimal[]{r.opexSharePercent(), r.turnoverRentPercent()})
            if (p != null && (p.signum() < 0 || p.compareTo(BigDecimal.valueOf(100)) > 0)) throw bad("A percentage is between 0 and 100.", "PERCENT");
        jdbc.update("UPDATE leases SET lease_type = ?, opex_share_pct = ?, turnover_rent_pct = ?, updated_at = now() WHERE id = ?",
                type, r.opexSharePercent(), r.turnoverRentPercent(), leaseId);
        return terms(t, leaseId);
    }

    @Transactional
    public void recordTurnover(TenantId t, UUID leaseId, int year, int month, BigDecimal turnover, UUID user) {
        Terms tm = terms(t, leaseId);
        if (!"COMMERCIAL".equals(tm.leaseType()) || tm.turnoverRentPercent() == null) throw bad("This lease has no turnover rent.", "NO_TURNOVER_RENT");
        if (month < 1 || month > 12 || year < 2000 || year > 2100) throw bad("That month is not valid.", "MONTH");
        if (turnover == null || turnover.signum() < 0) throw bad("Turnover cannot be negative.", "AMOUNT");
        if (isPosted(leaseId, year)) throw bad("Turnover rent for " + year + " is already charged.", "POSTED");
        jdbc.update("""
                INSERT INTO property_turnover (id, tenant_id, lease_id, period_year, period_month, turnover, reported_by) VALUES (?,?,?,?,?,?,?)
                ON CONFLICT (lease_id, period_year, period_month) DO UPDATE SET turnover = EXCLUDED.turnover, reported_by = EXCLUDED.reported_by, reported_at = now()""",
                UUID.randomUUID(), t.getValue(), leaseId, year, month, turnover, user);
    }

    private boolean isPosted(UUID leaseId, int year) {
        Integer n = jdbc.queryForObject("SELECT count(*) FROM lease_transactions WHERE lease_id = ? AND tx_type = 'CHARGE' AND charge_type = 'TURNOVER' AND period_year = ? AND reversed = FALSE", Integer.class, leaseId, year);
        return n != null && n > 0;
    }

    public TurnoverView turnover(TenantId t, UUID leaseId, int year) {
        Terms tm = terms(t, leaseId);
        List<TurnoverMonth> months = jdbc.query("SELECT period_month, turnover FROM property_turnover WHERE lease_id = ? AND period_year = ? ORDER BY period_month",
                (rs, i) -> new TurnoverMonth(rs.getInt(1), rs.getBigDecimal(2)), leaseId, year);
        BigDecimal total = months.stream().map(TurnoverMonth::turnover).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal base = baseRent(leaseId, year);
        BigDecimal top = tm.turnoverRentPercent() == null ? BigDecimal.ZERO.setScale(2) : CommercialRules.turnoverTopUp(total, tm.turnoverRentPercent(), base);
        return new TurnoverView(year, tm.turnoverRentPercent(), months, total, base, top, isPosted(leaseId, year));
    }

    private BigDecimal baseRent(UUID leaseId, int year) {
        return jdbc.queryForObject("SELECT COALESCE(SUM(amount_excl), 0) FROM lease_transactions WHERE lease_id = ? AND tx_type = 'CHARGE' AND charge_type = 'RENT' AND reversed = FALSE AND period_year = ?", BigDecimal.class, leaseId, year);
    }

    /** Charges the turnover rent shortfall for the year. Needs all twelve months reported unless {@code allowPartial}. Once only. */
    @Transactional
    public TurnoverView postTurnover(TenantId t, UUID leaseId, int year, boolean allowPartial, UUID user) {
        TurnoverView v = turnover(t, leaseId, year);
        if (v.posted()) throw new HandyFlowException("Turnover rent for " + year + " is already charged.", HttpStatus.CONFLICT, "POSTED");
        if (v.months().size() < 12 && !allowPartial) throw bad("Only " + v.months().size() + " of 12 months of turnover are reported.", "INCOMPLETE");
        if (v.topUp().signum() <= 0) throw bad("The turnover rent is not more than the base rent charged, so nothing is due.", "NOTHING_DUE");
        ledger.postCharge(t, ledger.lease(t, leaseId), "TURNOVER", "Turnover rent " + year, year, 12, LocalDate.now(), v.topUp(), null, null, user, null);
        return turnover(t, leaseId, year);
    }

    public OpexView opex(TenantId t, UUID leaseId, int year, BigDecimal actualCosts) {
        Terms tm = terms(t, leaseId);
        if (!"COMMERCIAL".equals(tm.leaseType()) || tm.opexSharePercent() == null) throw bad("This lease has no operating cost share.", "NO_OPEX");
        if (actualCosts == null || actualCosts.signum() < 0) throw bad("Give the building's actual operating costs for the year.", "AMOUNT");
        BigDecimal billed = jdbc.queryForObject("SELECT COALESCE(SUM(amount_excl), 0) FROM lease_transactions WHERE lease_id = ? AND tx_type = 'CHARGE' AND charge_type = 'OPEX' AND reversed = FALSE AND period_year = ? AND description NOT LIKE 'Operating cost reconciliation%'", BigDecimal.class, leaseId, year);
        BigDecimal up = CommercialRules.opexTrueUp(actualCosts, tm.opexSharePercent(), billed);
        Integer done = jdbc.queryForObject("SELECT count(*) FROM lease_transactions WHERE lease_id = ? AND tx_type = 'CHARGE' AND charge_type = 'OPEX' AND reversed = FALSE AND period_year = ? AND period_month = 12 AND description LIKE 'Operating cost reconciliation%'", Integer.class, leaseId, year);
        String msg = up.signum() > 0 ? "The tenant owes R" + up + " more." : up.signum() < 0 ? "The tenant paid R" + up.negate() + " too much. Refund it or credit it against later charges." : "The estimates were exactly right.";
        return new OpexView(year, tm.opexSharePercent(), actualCosts, billed, up, done != null && done > 0, msg);
    }

    /** Charges the shortfall. An overpayment is not posted here: it has to be refunded or credited by a person. */
    @Transactional
    public OpexView postOpex(TenantId t, UUID leaseId, int year, BigDecimal actualCosts, UUID user) {
        OpexView v = opex(t, leaseId, year, actualCosts);
        if (v.posted()) throw new HandyFlowException("This year is already reconciled.", HttpStatus.CONFLICT, "POSTED");
        if (v.trueUp().signum() <= 0) throw bad("There is nothing to charge. " + v.message(), "NOTHING_DUE");
        ledger.postCharge(t, ledger.lease(t, leaseId), "OPEX", "Operating cost reconciliation " + year, year, 12, LocalDate.now(), v.trueUp(), null, null, user, null);
        return opex(t, leaseId, year, actualCosts);
    }
}
