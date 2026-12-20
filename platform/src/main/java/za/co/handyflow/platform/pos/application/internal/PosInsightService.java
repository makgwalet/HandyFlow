package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** POS-9: the "who stands out" report and the CSV export of transactions. Read-only apart from the audit line for an export. */
@Service
@RequiredArgsConstructor
public class PosInsightService {

    public record Person(String key, String name, int sales, BigDecimal salesTotal, BigDecimal discountTotal, int refunds, BigDecimal refundsTotal,
                         int voids, BigDecimal voidsTotal, int paidOuts, BigDecimal paidOutsTotal, int shortShifts, BigDecimal shortTotal, List<String> flags) {}

    public record Fraud(LocalDate from, LocalDate to, Person everyone, List<Person> people, List<String> notes) {}

    static final int MAX_EXPORT_ROWS = 50_000;

    private final JdbcTemplate jdbc;
    private final AuditTrailFacade trail;

    @Transactional(readOnly = true)
    public Fraud fraud(TenantId t, LocalDate from, LocalDate to) {
        String bad = PosReportRangeRules.problem(from, to);
        if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, "POS_RANGE_INVALID");
        Timestamp a = Timestamp.valueOf(from.atStartOfDay()), b = Timestamp.valueOf(to.plusDays(1).atStartOfDay());
        UUID tid = t.getValue();
        Map<String, Acc> by = new LinkedHashMap<>();

        jdbc.query("SELECT served_by, served_by_name, COUNT(*), COALESCE(SUM(total_amount),0), COALESCE(SUM(discount_amount),0) FROM pos_transactions "
                        + "WHERE tenant_id = ? AND original_transaction_id IS NULL AND status IN ('COMPLETED','REFUNDED') AND created_at >= ? AND created_at < ? GROUP BY served_by, served_by_name",
                rs -> { Acc x = acc(by, rs.getObject(1, UUID.class), rs.getString(2)); x.sales += rs.getInt(3); x.salesTotal = x.salesTotal.add(rs.getBigDecimal(4)); x.discount = x.discount.add(rs.getBigDecimal(5)); },
                tid, a, b);
        jdbc.query("SELECT served_by, served_by_name, COUNT(*), COALESCE(SUM(total_amount),0) FROM pos_transactions "
                        + "WHERE tenant_id = ? AND original_transaction_id IS NOT NULL AND status = 'COMPLETED' AND created_at >= ? AND created_at < ? GROUP BY served_by, served_by_name",
                rs -> { Acc x = acc(by, rs.getObject(1, UUID.class), rs.getString(2)); x.refunds += rs.getInt(3); x.refundsTotal = x.refundsTotal.add(rs.getBigDecimal(4)); },
                tid, a, b);
        // A void is shown against the cashier who rang the sale: the sale does not record who voided it (the audit trail does).
        jdbc.query("SELECT served_by, served_by_name, COUNT(*), COALESCE(SUM(total_amount),0) FROM pos_transactions "
                        + "WHERE tenant_id = ? AND original_transaction_id IS NULL AND status = 'VOIDED' AND voided_at >= ? AND voided_at < ? GROUP BY served_by, served_by_name",
                rs -> { Acc x = acc(by, rs.getObject(1, UUID.class), rs.getString(2)); x.voids += rs.getInt(3); x.voidsTotal = x.voidsTotal.add(rs.getBigDecimal(4)); },
                tid, a, b);
        jdbc.query("SELECT created_by, created_by_name, COUNT(*), COALESCE(SUM(amount),0) FROM pos_cash_movements "
                        + "WHERE tenant_id = ? AND movement_type = 'PAID_OUT' AND COALESCE(reason,'') NOT LIKE 'Layby %' AND created_at >= ? AND created_at < ? GROUP BY created_by, created_by_name",
                rs -> { Acc x = acc(by, rs.getObject(1, UUID.class), rs.getString(2)); x.paidOuts += rs.getInt(3); x.paidOutsTotal = x.paidOutsTotal.add(rs.getBigDecimal(4)); },
                tid, a, b);
        jdbc.query("SELECT closed_by, closed_by_name, COUNT(*), COALESCE(SUM(cash_variance),0) FROM pos_cash_sessions "
                        + "WHERE tenant_id = ? AND status = 'CLOSED' AND cash_variance < 0 AND closed_at >= ? AND closed_at < ? GROUP BY closed_by, closed_by_name",
                rs -> { Acc x = acc(by, rs.getObject(1, UUID.class), rs.getString(2)); x.shortShifts += rs.getInt(3); x.shortTotal = x.shortTotal.add(rs.getBigDecimal(4)); },
                tid, a, b);

        List<PosFraudRules.Row> rows = new ArrayList<>();
        by.forEach((k, x) -> rows.add(new PosFraudRules.Row(k, x.name, x.sales, x.salesTotal, x.discount, x.refunds, x.refundsTotal, x.voids, x.voidsTotal,
                x.paidOuts, x.paidOutsTotal, x.shortShifts, x.shortTotal)));
        PosFraudRules.Row all = PosFraudRules.total(rows);
        List<Person> people = rows.stream().map(r -> person(r, PosFraudRules.flags(r, all)))
                .sorted((p, q) -> q.flags().size() != p.flags().size() ? Integer.compare(q.flags().size(), p.flags().size()) : q.salesTotal().compareTo(p.salesTotal())).toList();
        return new Fraud(from, to, person(all, List.of()), people, List.of(
                "A flag is a reason to look, not proof. A cashier is only flagged once they have at least R1 000 of sales in the period.",
                "Refunds, voids and discounts are compared with everyone else: a flag needs at least twice their rate.",
                "A void is shown against the cashier who rang the sale. Who pressed Void is in the audit trail.",
                "Days are South African days."));
    }

    private static Person person(PosFraudRules.Row r, List<String> flags) {
        return new Person(r.key(), r.name(), r.sales(), r.salesTotal(), r.discountTotal(), r.refunds(), r.refundsTotal(), r.voids(), r.voidsTotal(),
                r.paidOuts(), r.paidOutsTotal(), r.shortShifts(), r.shortTotal(), flags);
    }

    private static final class Acc {
        String name; int sales, refunds, voids, paidOuts, shortShifts;
        BigDecimal salesTotal = BigDecimal.ZERO, discount = BigDecimal.ZERO, refundsTotal = BigDecimal.ZERO, voidsTotal = BigDecimal.ZERO,
                paidOutsTotal = BigDecimal.ZERO, shortTotal = BigDecimal.ZERO;
    }

    private static Acc acc(Map<String, Acc> m, UUID id, String name) {
        String key = id != null ? id.toString() : "name:" + (name == null ? "unknown" : name);
        return m.computeIfAbsent(key, k -> { Acc x = new Acc(); x.name = name == null || name.isBlank() ? "Unknown" : name; return x; });
    }

    /** Every sale and refund in the range as CSV (UTF-8 with a byte-order mark so Excel reads it correctly). Recorded in the audit trail. */
    @Transactional
    public byte[] transactionsCsv(TenantId t, LocalDate from, LocalDate to, UUID by) {
        String bad = PosReportRangeRules.problem(from, to);
        if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, "POS_RANGE_INVALID");
        Timestamp a = Timestamp.valueOf(from.atStartOfDay()), b = Timestamp.valueOf(to.plusDays(1).atStartOfDay());
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append(PosCsv.row(List.of("Number", "Date and time", "Type", "Status", "Payment method", "Cashier", "Customer", "Subtotal", "VAT",
                "Discount", "Total", "Original sale", "Refund reason", "Void reason")));
        int[] n = {0};
        jdbc.query("SELECT t.transaction_number, to_char(t.created_at, 'YYYY-MM-DD HH24:MI'), CASE WHEN t.original_transaction_id IS NULL THEN 'Sale' ELSE 'Refund' END, "
                        + "t.status, t.payment_method, t.served_by_name, t.customer_name, t.subtotal, t.vat_amount, t.discount_amount, t.total_amount, o.transaction_number, t.refund_reason, t.voided_reason "
                        + "FROM pos_transactions t LEFT JOIN pos_transactions o ON o.id = t.original_transaction_id AND o.tenant_id = t.tenant_id "
                        + "WHERE t.tenant_id = ? AND t.created_at >= ? AND t.created_at < ? ORDER BY t.created_at, t.transaction_number LIMIT " + (MAX_EXPORT_ROWS + 1),
                rs -> {
                    n[0]++;
                    if (n[0] > MAX_EXPORT_ROWS) return;
                    List<Object> v = new ArrayList<>();
                    for (int i = 1; i <= 14; i++) v.add(rs.getObject(i));
                    sb.append(PosCsv.row(v));
                }, t.getValue(), a, b);
        if (n[0] > MAX_EXPORT_ROWS) throw new HandyFlowException("That is more than " + MAX_EXPORT_ROWS + " rows. Choose a shorter period.", HttpStatus.BAD_REQUEST, "POS_EXPORT_TOO_BIG");
        trail.record(t, "POS_EXPORT_TRANSACTIONS", "POS_EXPORT", t.getValue(), null, Map.of("from", from.toString(), "to", to.toString(), "rows", n[0], "by", String.valueOf(by)));
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }
}
