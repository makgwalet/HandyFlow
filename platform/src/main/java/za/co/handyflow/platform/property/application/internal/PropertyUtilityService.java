package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.property.domain.model.UtilityRules;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;

/** Meters, readings, tariff billing and sharing a municipal bill between units (PR-27). Charges go onto the lease as UTILITIES, once per unit and month. */
@Service
@RequiredArgsConstructor
public class PropertyUtilityService {

    public record Meter(UUID id, UUID propertyId, UUID unitId, String unit, String kind, String number, BigDecimal lastReading, LocalDate lastDate, boolean active) {}
    public record MeterRequest(UUID propertyId, UUID unitId, String kind, String number) {}
    public record ReadingRequest(LocalDate date, BigDecimal reading, String note) {}
    public record Tariff(String kind, LocalDate effectiveFrom, BigDecimal ratePerUnit, BigDecimal basicCharge) {}
    public record Line(UUID unitId, String unit, UUID leaseId, String lessee, BigDecimal previous, BigDecimal current, BigDecimal consumption, BigDecimal amount, boolean billed, String problem) {}
    public record Result(int billed, int skipped, List<Line> lines) {}

    private static final Set<String> KINDS = Set.of("ELECTRICITY", "WATER", "GAS");

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;

    // ── Meters and readings ─────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Meter> meters(TenantId t, UUID propertyId) {
        return jdbc.query("""
                SELECT m.id, m.property_id, m.unit_id, u.unit_number, m.kind, m.meter_number, m.active,
                       (SELECT r.reading FROM property_meter_readings r WHERE r.meter_id = m.id ORDER BY r.reading_date DESC LIMIT 1),
                       (SELECT r.reading_date FROM property_meter_readings r WHERE r.meter_id = m.id ORDER BY r.reading_date DESC LIMIT 1)
                  FROM property_meters m LEFT JOIN property_units u ON u.id = m.unit_id
                 WHERE m.tenant_id = ? AND m.property_id = ? ORDER BY m.kind, u.unit_number NULLS FIRST, m.meter_number""",
                (rs, i) -> new Meter(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getBigDecimal(8), rs.getDate(9) == null ? null : rs.getDate(9).toLocalDate(), rs.getBoolean(7)), t.getValue(), propertyId);
    }

    @Transactional
    public List<Meter> addMeter(TenantId t, MeterRequest r) {
        String kind = r.kind() == null ? "" : r.kind().toUpperCase();
        if (!KINDS.contains(kind)) throw bad("Choose electricity, water or gas.", "KIND");
        if (r.number() == null || r.number().isBlank()) throw bad("Enter the meter number.", "NUMBER");
        propertyOk(t, r.propertyId());
        if (r.unitId() != null && jdbc.queryForObject("SELECT count(*) FROM property_units WHERE id = ? AND property_id = ?", Integer.class, r.unitId(), r.propertyId()) == 0)
            throw bad("That unit is not in this property.", "UNIT");
        try {
            jdbc.update("INSERT INTO property_meters (id, tenant_id, property_id, unit_id, kind, meter_number) VALUES (?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), t.getValue(), r.propertyId(), r.unitId(), kind, r.number().trim());
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("That meter number is already on file.", HttpStatus.CONFLICT, "METER_EXISTS");
        }
        return meters(t, r.propertyId());
    }

    @Transactional
    public List<Meter> addReading(TenantId t, UUID meterId, ReadingRequest r, UUID user) {
        Map<String, Object> m = meter(t, meterId);
        if (r.date() == null || r.date().isAfter(LocalDate.now())) throw bad("Give the date of the reading (not in the future).", "DATE");
        if (r.reading() == null || r.reading().signum() < 0) throw bad("Enter the meter reading.", "READING");
        List<BigDecimal> before = jdbc.query("SELECT reading FROM property_meter_readings WHERE meter_id = ? AND reading_date <= ? ORDER BY reading_date DESC LIMIT 1", (rs, i) -> rs.getBigDecimal(1), meterId, Date.valueOf(r.date()));
        if (!before.isEmpty() && r.reading().compareTo(before.get(0)) < 0)
            throw bad("This reading is lower than the one before it (" + before.get(0).stripTrailingZeros().toPlainString() + "). Check it, or add a note and a new meter if the meter was replaced.", "READING_LOW");
        List<BigDecimal> after = jdbc.query("SELECT reading FROM property_meter_readings WHERE meter_id = ? AND reading_date > ? ORDER BY reading_date LIMIT 1", (rs, i) -> rs.getBigDecimal(1), meterId, Date.valueOf(r.date()));
        if (!after.isEmpty() && r.reading().compareTo(after.get(0)) > 0) throw bad("This reading is higher than a later one. Check the date.", "READING_HIGH");
        try {
            jdbc.update("INSERT INTO property_meter_readings (id, tenant_id, meter_id, reading_date, reading, note, entered_by) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), t.getValue(), meterId, Date.valueOf(r.date()), r.reading(), blank(r.note()), user);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("There is already a reading for that date.", HttpStatus.CONFLICT, "READING_EXISTS");
        }
        return meters(t, (UUID) m.get("property_id"));
    }

    // ── Tariffs ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Tariff> tariffs(TenantId t, UUID propertyId) {
        propertyOk(t, propertyId);
        return jdbc.query("SELECT kind, effective_from, rate_per_unit, basic_charge FROM property_utility_tariffs WHERE tenant_id = ? AND property_id = ? ORDER BY kind, effective_from DESC",
                (rs, i) -> new Tariff(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getBigDecimal(3), rs.getBigDecimal(4)), t.getValue(), propertyId);
    }

    @Transactional
    public List<Tariff> saveTariff(TenantId t, UUID propertyId, Tariff r) {
        propertyOk(t, propertyId);
        String kind = r.kind() == null ? "" : r.kind().toUpperCase();
        if (!KINDS.contains(kind)) throw bad("Choose electricity, water or gas.", "KIND");
        if (r.effectiveFrom() == null) throw bad("Give the date the rate starts.", "DATE");
        if (r.ratePerUnit() == null || r.ratePerUnit().signum() < 0) throw bad("Enter the rate per unit.", "RATE");
        jdbc.update("""
                INSERT INTO property_utility_tariffs (tenant_id, property_id, kind, effective_from, rate_per_unit, basic_charge) VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (property_id, kind, effective_from) DO UPDATE SET rate_per_unit = EXCLUDED.rate_per_unit, basic_charge = EXCLUDED.basic_charge""",
                t.getValue(), propertyId, kind, Date.valueOf(r.effectiveFrom()), r.ratePerUnit(), r.basicCharge() == null ? BigDecimal.ZERO : r.basicCharge());
        return tariffs(t, propertyId);
    }

    // ── Billing from readings ───────────────────────────────────────────────

    /** What each unit would be charged for the month, from its meter and the property's rate. Posts nothing. */
    @Transactional(readOnly = true)
    public Result preview(TenantId t, UUID propertyId, String kind, int year, int month) {
        return new Result(0, 0, lines(t, propertyId, kind(kind), year, month));
    }

    /** Posts the lines that have no problem and were not billed before. Safe to run twice. */
    @Transactional
    public Result bill(TenantId t, UUID propertyId, String kind, int year, int month, UUID user) {
        String k = kind(kind);
        List<Line> lines = lines(t, propertyId, k, year, month);
        int billed = 0, skipped = 0;
        List<Line> out = new ArrayList<>();
        for (Line l : lines) {
            if (l.billed() || l.problem() != null) { skipped++; out.add(l); continue; }
            post(t, propertyId, l, k, year, month, "TARIFF", l.consumption(), l.amount(), user);
            billed++;
            out.add(new Line(l.unitId(), l.unit(), l.leaseId(), l.lessee(), l.previous(), l.current(), l.consumption(), l.amount(), true, null));
        }
        return new Result(billed, skipped, out);
    }

    // ── Sharing a municipal bill ────────────────────────────────────────────

    /**
     * Shares the property's municipal bill between the units that have a lease in the month: by what each unit's meter used (BY_USE),
     * or equally (EQUAL). The shares add up to the bill to the cent. Units already billed for the month are left out.
     */
    @Transactional
    public Result apportion(TenantId t, UUID propertyId, String kind, int year, int month, BigDecimal billTotal, String method, boolean post, UUID user) {
        String k = kind(kind);
        if (billTotal == null || billTotal.signum() <= 0) throw bad("Enter the amount of the municipal bill (before VAT).", "AMOUNT");
        boolean byUse = "BY_USE".equalsIgnoreCase(method);
        if (!byUse && !"EQUAL".equalsIgnoreCase(method)) throw bad("Choose by use or equal shares.", "METHOD");
        List<Line> base = lines(t, propertyId, k, year, month, false);
        if (jdbc.queryForObject("SELECT count(*) FROM property_utility_bills WHERE property_id = ? AND kind = ? AND period_year = ? AND period_month = ?", Integer.class, propertyId, k, year, month) > 0)
            throw new HandyFlowException("Some units were already billed for this month. Bill the whole month in one go, or reverse the earlier charges first.", HttpStatus.CONFLICT, "ALREADY_BILLED");
        List<Line> eligible = base.stream().filter(l -> l.leaseId() != null && (!byUse || l.problem() == null || l.consumption() != null)).toList();
        if (eligible.isEmpty()) throw bad("No unit with a lease " + (byUse ? "and readings " : "") + "was found for this month.", "NO_UNITS");
        List<BigDecimal> weights = eligible.stream().map(l -> byUse && l.consumption() != null ? l.consumption() : BigDecimal.ONE).toList();
        List<BigDecimal> shares = UtilityRules.apportion(billTotal.setScale(2, java.math.RoundingMode.HALF_UP), weights);
        List<Line> out = new ArrayList<>();
        int billed = 0;
        for (int i = 0; i < eligible.size(); i++) {
            Line l = eligible.get(i);
            BigDecimal share = shares.get(i);
            if (share.signum() <= 0) { out.add(new Line(l.unitId(), l.unit(), l.leaseId(), l.lessee(), l.previous(), l.current(), l.consumption(), share, false, "Share is nothing")); continue; }
            if (post) { post(t, propertyId, l, k, year, month, "APPORTION", l.consumption(), share, user); billed++; }
            out.add(new Line(l.unitId(), l.unit(), l.leaseId(), l.lessee(), l.previous(), l.current(), l.consumption(), share, post, null));
        }
        return new Result(billed, eligible.size() - billed, out);
    }

    // ── Internals ───────────────────────────────────────────────────────────

    private List<Line> lines(TenantId t, UUID propertyId, String kind, int year, int month) { return lines(t, propertyId, kind, year, month, true); }

    private List<Line> lines(TenantId t, UUID propertyId, String kind, int year, int month, boolean needTariff) {
        propertyOk(t, propertyId);
        LocalDate end = YearMonth.of(year, month).atEndOfMonth(), prevEnd = YearMonth.of(year, month).minusMonths(1).atEndOfMonth();
        Tariff tariff = tariffAt(t, propertyId, kind, end);
        List<Map<String, Object>> units = jdbc.queryForList("""
                SELECT u.id AS unit_id, u.unit_number, m.id AS meter_id,
                       (SELECT l.id FROM leases l WHERE l.unit_id = u.id AND l.deleted_at IS NULL AND l.status IN ('ACTIVE','TERMINATED','EXPIRED') AND l.start_date <= ? AND (l.end_date IS NULL OR l.end_date >= ?) ORDER BY l.start_date DESC LIMIT 1) AS lease_id
                  FROM property_units u LEFT JOIN property_meters m ON m.unit_id = u.id AND m.kind = ? AND m.active
                 WHERE u.property_id = ? AND u.tenant_id = ? ORDER BY u.unit_number""", Date.valueOf(end), Date.valueOf(end), kind, propertyId, t.getValue());
        List<Line> out = new ArrayList<>();
        for (Map<String, Object> u : units) {
            UUID unitId = (UUID) u.get("unit_id"), leaseId = (UUID) u.get("lease_id"), meterId = (UUID) u.get("meter_id");
            String unit = (String) u.get("unit_number");
            String lessee = leaseId == null ? null : jdbc.queryForObject("SELECT lessee_name FROM leases WHERE id = ?", String.class, leaseId);
            boolean billed = jdbc.queryForObject("SELECT count(*) FROM property_utility_bills WHERE property_id = ? AND unit_id = ? AND kind = ? AND period_year = ? AND period_month = ?", Integer.class, propertyId, unitId, kind, year, month) > 0;
            if (meterId == null) { out.add(new Line(unitId, unit, leaseId, lessee, null, null, null, null, billed, "No " + kind.toLowerCase() + " meter on this unit")); continue; }
            if (leaseId == null) { out.add(new Line(unitId, unit, null, null, null, null, null, null, billed, "No lease in this month")); continue; }
            BigDecimal cur = readingOnOrBefore(meterId, end), prev = readingOnOrBefore(meterId, prevEnd);
            if (cur == null) { out.add(new Line(unitId, unit, leaseId, lessee, prev, null, null, null, billed, "No reading for this month")); continue; }
            if (prev == null) { out.add(new Line(unitId, unit, leaseId, lessee, null, cur, null, null, billed, "Needs an earlier reading to work out use")); continue; }
            BigDecimal use = UtilityRules.consumption(prev, cur);
            if (use == null) { out.add(new Line(unitId, unit, leaseId, lessee, prev, cur, null, null, billed, "Reading is lower than the last one")); continue; }
            if (tariff == null) { out.add(new Line(unitId, unit, leaseId, lessee, prev, cur, use, null, billed, needTariff ? "No rate set for this month" : null)); continue; }
            BigDecimal amount = UtilityRules.amount(use, tariff.ratePerUnit(), tariff.basicCharge());
            out.add(new Line(unitId, unit, leaseId, lessee, prev, cur, use, amount, billed, amount.signum() <= 0 ? "Nothing to charge" : null));
        }
        return out;
    }

    private void post(TenantId t, UUID propertyId, Line l, String kind, int year, int month, String method, BigDecimal consumption, BigDecimal amount, UUID user) {
        LocalDate due = YearMonth.of(year, month).atEndOfMonth();
        String what = kind.charAt(0) + kind.substring(1).toLowerCase() + " " + year + "-" + String.format("%02d", month) + (consumption == null ? "" : " (" + consumption.stripTrailingZeros().toPlainString() + " units)");
        UUID bill = UUID.randomUUID();
        // Claim the month first: a second run (or click) stops here instead of charging twice.
        try {
            jdbc.update("INSERT INTO property_utility_bills (id, tenant_id, property_id, unit_id, lease_id, kind, period_year, period_month, method, consumption, amount_excl, created_by) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                    bill, t.getValue(), propertyId, l.unitId(), l.leaseId(), kind, year, month, method, consumption, amount, user);
        } catch (org.springframework.dao.DuplicateKeyException e) { return; }
        UUID tx = ledger.postCharge(t, ledger.lease(t, l.leaseId()), "UTILITIES", what, year, month, due, amount, null, null, user, null);
        jdbc.update("UPDATE property_utility_bills SET tx_id = ? WHERE id = ?", tx, bill);
    }

    private Tariff tariffAt(TenantId t, UUID propertyId, String kind, LocalDate on) {
        List<Tariff> r = jdbc.query("SELECT kind, effective_from, rate_per_unit, basic_charge FROM property_utility_tariffs WHERE tenant_id = ? AND property_id = ? AND kind = ? AND effective_from <= ? ORDER BY effective_from DESC LIMIT 1",
                (rs, i) -> new Tariff(rs.getString(1), rs.getDate(2).toLocalDate(), rs.getBigDecimal(3), rs.getBigDecimal(4)), t.getValue(), propertyId, kind, Date.valueOf(on));
        return r.isEmpty() ? null : r.get(0);
    }

    private BigDecimal readingOnOrBefore(UUID meterId, LocalDate on) {
        List<BigDecimal> r = jdbc.query("SELECT reading FROM property_meter_readings WHERE meter_id = ? AND reading_date <= ? ORDER BY reading_date DESC LIMIT 1", (rs, i) -> rs.getBigDecimal(1), meterId, Date.valueOf(on));
        return r.isEmpty() ? null : r.get(0);
    }

    private Map<String, Object> meter(TenantId t, UUID id) {
        List<Map<String, Object>> r = jdbc.queryForList("SELECT * FROM property_meters WHERE id = ? AND tenant_id = ?", id, t.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Meter", id.toString());
        return r.get(0);
    }

    private void propertyOk(TenantId t, UUID propertyId) {
        Integer n = propertyId == null ? 0 : jdbc.queryForObject("SELECT count(*) FROM properties WHERE id = ? AND tenant_id = ? AND deleted_at IS NULL", Integer.class, propertyId, t.getValue());
        if (n == null || n == 0) throw new ResourceNotFoundException("Property", String.valueOf(propertyId));
    }

    private static String kind(String k) {
        String v = k == null ? "" : k.toUpperCase();
        if (!KINDS.contains(v)) throw bad("Choose electricity, water or gas.", "KIND");
        return v;
    }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
    private static HandyFlowException bad(String m, String code) { return new HandyFlowException(m, HttpStatus.BAD_REQUEST, code); }
}
