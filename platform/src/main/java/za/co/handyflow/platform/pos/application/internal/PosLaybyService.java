package za.co.handyflow.platform.pos.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.crm.CrmFacade;
import za.co.handyflow.platform.pos.dto.PriceCartRequest;
import za.co.handyflow.platform.pos.dto.PriceCartResponse;
import za.co.handyflow.platform.pos.dto.ProcessSaleRequest;
import za.co.handyflow.platform.shared.BusinessException;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.NotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * POS-9b: layby. A customer pays a deposit and then instalments; the goods are taken out of stock when it starts and handed over when it is paid.
 * The sale (and so the VAT, revenue and tax invoice) is made at handover, as an ordinary cash sale. Because the customer's money already went
 * into the drawer (or the card machine) earlier, the handover also takes the same amount out of the drawer as a "Layby handover" paid-out, so the
 * cash-up balances. Those movements are not expenses and are left out of the paid-outs journal and the fraud report.
 */
@Service
@RequiredArgsConstructor
public class PosLaybyService {

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    public record Settings(boolean enabled, BigDecimal cancelFeePct, BigDecimal cancelFeeMin, int maxMonths, BigDecimal minDepositPct) {}
    public record Item(UUID catalogueItemId, BigDecimal qty) {}
    public record Create(UUID customerId, List<Item> items, BigDecimal deposit, String method, String reference, Integer months, String notes) {}
    public record Pay(BigDecimal amount, String method, String reference) {}
    public record Cancel(String reason, String refundMethod, String refundReference) {}
    public record Line(UUID catalogueItemId, String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal lineTotal) {}
    public record Payment(String kind, String method, BigDecimal amount, String reference, Instant at, String by) {}
    public record Row(UUID id, String number, UUID customerId, String customerName, String status, BigDecimal total, BigDecimal paid,
                      BigDecimal balance, LocalDate dueDate, boolean overdue, Instant createdAt) {}
    public record Detail(Row row, String notes, List<Line> lines, List<Payment> payments, UUID saleTransactionId, BigDecimal cancelFee, BigDecimal refundAmount, String cancelReason) {}

    private final JdbcTemplate jdbc;
    private final PosSettingsService posSettings;
    private final PosSettingsAuditLog auditLog;
    private final PosService pos;
    private final CrmFacade crm;
    private final AuditTrailFacade trail;

    // ── settings ────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Settings settings(TenantId t) {
        return jdbc.query("SELECT layby_enabled, layby_cancel_fee_pct, layby_cancel_fee_min, layby_max_months, layby_min_deposit_pct FROM pos_settings WHERE tenant_id = ?",
                rs -> rs.next() ? new Settings(rs.getBoolean(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getInt(4), rs.getBigDecimal(5))
                        : new Settings(false, new BigDecimal("10"), new BigDecimal("50"), 6, new BigDecimal("10")), t.getValue());
    }

    @Transactional
    public Settings updateSettings(TenantId t, Settings req) {
        String bad = PosLaybyRules.settingsProblem(req.cancelFeePct(), req.cancelFeeMin(), req.maxMonths(), req.minDepositPct());
        if (bad != null) throw new HandyFlowException(bad, HttpStatus.BAD_REQUEST, "POS_LAYBY_SETTINGS_INVALID");
        posSettings.ensureRow(t);
        Settings before = settings(t);
        jdbc.update("UPDATE pos_settings SET layby_enabled = ?, layby_cancel_fee_pct = ?, layby_cancel_fee_min = ?, layby_max_months = ?, layby_min_deposit_pct = ?, updated_at = NOW() WHERE tenant_id = ?",
                req.enabled(), req.cancelFeePct(), req.cancelFeeMin(), req.maxMonths(), req.minDepositPct(), t.getValue());
        List<PosSetupRules.Change> changes = new ArrayList<>();
        if (before.enabled() != req.enabled()) changes.add(new PosSetupRules.Change("laybyEnabled", String.valueOf(before.enabled()), String.valueOf(req.enabled())));
        if (before.cancelFeePct().compareTo(req.cancelFeePct()) != 0) changes.add(new PosSetupRules.Change("laybyCancelFeePct", before.cancelFeePct().toPlainString(), req.cancelFeePct().toPlainString()));
        if (before.cancelFeeMin().compareTo(req.cancelFeeMin()) != 0) changes.add(new PosSetupRules.Change("laybyCancelFeeMin", before.cancelFeeMin().toPlainString(), req.cancelFeeMin().toPlainString()));
        if (before.maxMonths() != req.maxMonths()) changes.add(new PosSetupRules.Change("laybyMaxMonths", String.valueOf(before.maxMonths()), String.valueOf(req.maxMonths())));
        if (before.minDepositPct().compareTo(req.minDepositPct()) != 0) changes.add(new PosSetupRules.Change("laybyMinDepositPct", before.minDepositPct().toPlainString(), req.minDepositPct().toPlainString()));
        auditLog.record(t, changes, "SETTINGS");
        return settings(t);
    }

    // ── reading ─────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<Row> list(TenantId t, String status, UUID customerId) {
        String st = status == null || status.isBlank() ? null : status.trim().toUpperCase();
        if (st != null && !List.of("ACTIVE", "COMPLETED", "CANCELLED").contains(st)) throw new BusinessException("Status must be ACTIVE, COMPLETED or CANCELLED");
        LocalDate today = LocalDate.now(SAST);
        return jdbc.query("SELECT id, layby_number, customer_id, customer_name, status, total_amount, paid_amount, due_date, created_at FROM pos_laybys "
                        + "WHERE tenant_id = ? AND (?::text IS NULL OR status = ?) AND (?::uuid IS NULL OR customer_id = ?) ORDER BY created_at DESC LIMIT 200",
                (rs, i) -> row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5),
                        rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getDate(8).toLocalDate(), rs.getTimestamp(9).toInstant(), today),
                t.getValue(), st, st, customerId, customerId);
    }

    @Transactional(readOnly = true)
    public Detail detail(TenantId t, UUID id) {
        LocalDate today = LocalDate.now(SAST);
        Detail d = jdbc.query("SELECT id, layby_number, customer_id, customer_name, status, total_amount, paid_amount, due_date, created_at, notes, sale_transaction_id, cancel_fee, refund_amount, cancel_reason "
                        + "FROM pos_laybys WHERE id = ? AND tenant_id = ?",
                rs -> rs.next() ? new Detail(row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5),
                        rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getDate(8).toLocalDate(), rs.getTimestamp(9).toInstant(), today),
                        rs.getString(10), null, null, rs.getObject(11, UUID.class), rs.getBigDecimal(12), rs.getBigDecimal(13), rs.getString(14)) : null,
                id, t.getValue());
        if (d == null) throw new NotFoundException("Layby not found");
        List<Line> lines = jdbc.query("SELECT catalogue_item_id, item_name, qty, unit_price, line_total FROM pos_layby_items WHERE layby_id = ? AND tenant_id = ? ORDER BY item_name",
                (rs, i) -> new Line(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5)), id, t.getValue());
        List<Payment> pays = jdbc.query("SELECT kind, method, amount, reference, created_at, created_by_name FROM pos_layby_payments WHERE layby_id = ? AND tenant_id = ? ORDER BY created_at",
                (rs, i) -> new Payment(rs.getString(1), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getTimestamp(5).toInstant(), rs.getString(6)), id, t.getValue());
        return new Detail(d.row(), d.notes(), lines, pays, d.saleTransactionId(), d.cancelFee(), d.refundAmount(), d.cancelReason());
    }

    private static Row row(UUID id, String number, UUID cust, String custName, String status, BigDecimal total, BigDecimal paid, LocalDate due, Instant created, LocalDate today) {
        return new Row(id, number, cust, custName, status, total, paid, total.subtract(paid), due, PosLaybyRules.overdue(status, due, today), created);
    }

    // ── starting ────────────────────────────────────────────────────────────

    @Transactional
    public Detail create(TenantId t, UUID userId, String userName, UUID tillId, boolean manager, Create req) {
        Settings st = requireOn(t);
        if (req == null || req.items() == null || req.items().isEmpty()) throw new BusinessException("Add at least one item");
        if (req.items().size() > PosLaybyRules.MAX_LINES) throw new BusinessException("A layby can have at most " + PosLaybyRules.MAX_LINES + " lines");
        if (req.customerId() == null) throw new BusinessException("A layby needs a customer");
        var customer = crm.findCustomerById(t, req.customerId()).orElseThrow(() -> new BusinessException("That customer was not found. Choose again."));
        if (customer.isBlocked()) throw new BusinessException("This customer is blocked and cannot start a layby");
        String bad = PosLaybyRules.methodProblem(req.method());
        if (bad == null) bad = PosLaybyRules.termProblem(req.months(), st.maxMonths());
        if (bad != null) throw new BusinessException(bad);

        Map<UUID, BigDecimal> qtyBy = new HashMap<>();
        for (Item it : req.items()) {
            if (it == null || it.catalogueItemId() == null) throw new BusinessException("A layby can only hold catalogue items");
            if (it.qty() == null || it.qty().signum() <= 0) throw new BusinessException("Each quantity must be more than zero");
            qtyBy.merge(it.catalogueItemId(), it.qty(), BigDecimal::add);
        }
        List<ProcessSaleRequest.SaleLineItem> cart = new ArrayList<>();
        qtyBy.forEach((id, q) -> cart.add(new ProcessSaleRequest.SaleLineItem(id, null, q, null, null)));
        PriceCartResponse priced = pos.priceCart(t, new PriceCartRequest(cart, null));
        BigDecimal total = priced.total();
        bad = PosLaybyRules.depositProblem(req.deposit(), total, st.minDepositPct());
        if (bad == null) bad = PosCardRules.saleProblem(req.method(), req.deposit(), req.deposit(), req.reference());
        if (bad != null) throw new BusinessException(bad);

        UUID id = UUID.randomUUID();
        String number = PosLaybyRules.number(jdbc.queryForObject("SELECT nextval('pos_layby_seq')", Long.class));
        LocalDate due = PosLaybyRules.dueDate(LocalDate.now(SAST), req.months(), st.maxMonths());
        String notes = PosLaybyRules.text(req.notes(), 500);

        // Stock first: a short item refuses before anything is written.
        Map<UUID, String> names = new HashMap<>();
        priced.lines().forEach(l -> names.put(l.catalogueItemId(), l.itemName()));
        pos.holdStockForLayby(t, priced.lines().stream().map(l -> new PosStockPort.Line(l.catalogueItemId(), l.qty())).toList(), names, id, number, userId);

        jdbc.update("INSERT INTO pos_laybys (id, tenant_id, layby_number, customer_id, customer_name, status, total_amount, paid_amount, due_date, notes, created_by, created_by_name) "
                        + "VALUES (?,?,?,?,?, 'ACTIVE', ?, 0, ?, ?, ?, ?)",
                id, t.getValue(), number, req.customerId(), customer.name(), total, Date.valueOf(due), notes, userId, userName);
        for (PriceCartResponse.Line l : priced.lines()) {
            jdbc.update("INSERT INTO pos_layby_items (id, tenant_id, layby_id, catalogue_item_id, item_name, qty, unit_price, line_total, discount_pct) VALUES (?,?,?,?,?,?,?,?,?)",
                    UUID.randomUUID(), t.getValue(), id, l.catalogueItemId(), l.itemName(), l.qty(), l.unitPrice(), l.lineTotal(),
                    l.discountPct() == null ? BigDecimal.ZERO : l.discountPct());
        }
        takePayment(t, userId, userName, tillId, manager, id, number, req.deposit(), req.method(), req.reference());
        trail.record(t, "POS_LAYBY_STARTED", "POS_LAYBY", id, null, Map.of("number", number, "total", total, "deposit", req.deposit(), "customerId", req.customerId().toString()));
        return detail(t, id);
    }

    // ── paying ──────────────────────────────────────────────────────────────

    @Transactional
    public Detail pay(TenantId t, UUID userId, String userName, UUID tillId, boolean manager, UUID id, Pay req) {
        requireOn(t);
        Locked l = lock(t, id);
        if (!"ACTIVE".equals(l.status())) throw new BusinessException("This layby is " + l.status().toLowerCase() + " and takes no more payments");
        if (req == null) throw new BusinessException("Enter the payment");
        BigDecimal balance = l.total().subtract(l.paid());
        String bad = PosLaybyRules.methodProblem(req.method());
        if (bad == null) bad = PosLaybyRules.paymentProblem(req.amount(), balance);
        if (bad == null) bad = PosCardRules.saleProblem(req.method(), req.amount(), req.amount(), req.reference());
        if (bad != null) throw new BusinessException(bad);
        takePayment(t, userId, userName, tillId, manager, id, l.number(), req.amount(), req.method(), req.reference());
        trail.record(t, "POS_LAYBY_PAYMENT", "POS_LAYBY", id, null, Map.of("number", l.number(), "amount", req.amount(), "method", req.method()));
        return detail(t, id);
    }

    private void takePayment(TenantId t, UUID userId, String userName, UUID tillId, boolean manager, UUID id, String number, BigDecimal amount, String method, String reference) {
        UUID payId = UUID.randomUUID();
        UUID session = null;
        if ("CASH".equals(method)) {
            // Cash goes into the open drawer, so the cash-up expects it; it is not a sale yet.
            session = pos.recordLaybyCash(t, userId, userName, tillId, manager, "PAID_IN", amount, "Layby payment " + number, "layby:" + payId);
        }
        jdbc.update("INSERT INTO pos_layby_payments (id, tenant_id, layby_id, kind, method, amount, reference, cash_session_id, created_by, created_by_name) VALUES (?,?,?, 'PAYMENT', ?,?,?,?,?,?)",
                payId, t.getValue(), id, method, amount, reference == null || reference.isBlank() ? null : reference.trim(), session, userId, userName);
        jdbc.update("UPDATE pos_laybys SET paid_amount = paid_amount + ? WHERE id = ? AND tenant_id = ?", amount, id, t.getValue());
    }

    // ── collecting ──────────────────────────────────────────────────────────

    /** The customer collects: the goods are sold (an ordinary cash sale at the layby prices) and the drawer is squared with a "Layby handover" paid-out. */
    @Transactional
    public Detail collect(TenantId t, UUID userId, String userName, UUID tillId, boolean manager, UUID id) {
        requireOn(t);
        Locked l = lock(t, id);
        if (!"ACTIVE".equals(l.status())) throw new BusinessException("This layby is already " + l.status().toLowerCase());
        if (!PosLaybyRules.paidInFull(l.total(), l.paid())) throw new BusinessException("R" + l.total().subtract(l.paid()).toPlainString() + " is still owing on this layby");
        List<Line> lines = detail(t, id).lines();
        // Put the held goods back; the sale below takes them out again against the sale itself.
        pos.releaseStockForLayby(t, lines.stream().map(x -> new PosStockPort.Line(x.catalogueItemId(), x.qty())).toList(), id, l.number(), "Collected: sold on the sale", userId);
        // The price (and any promotion discount) agreed when the layby started is the price now.
        Map<UUID, BigDecimal> agreedPct = new HashMap<>();
        jdbc.query("SELECT catalogue_item_id, discount_pct FROM pos_layby_items WHERE layby_id = ? AND tenant_id = ?",
                rs -> { agreedPct.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)); }, id, t.getValue());
        List<ProcessSaleRequest.SaleLineItem> items = lines.stream()
                .map(x -> new ProcessSaleRequest.SaleLineItem(x.catalogueItemId(), x.name(), x.qty(), x.unitPrice(),
                        agreedPct.get(x.catalogueItemId()) != null && agreedPct.get(x.catalogueItemId()).signum() > 0 ? agreedPct.get(x.catalogueItemId()) : null)).toList();
        var sale = pos.processSale(t, userId, userName, new ProcessSaleRequest(l.customerId(), l.customerName(), items, "CASH", l.total(), "Layby " + l.number(), null, null, null,
                "Layby " + l.number(), "layby-" + id), true, tillId);
        // The money was taken earlier; the sale counted it as cash in the drawer again, so take it out once.
        pos.recordLaybyCash(t, userId, userName, tillId, manager, "PAID_OUT", l.total(), "Layby handover " + l.number(), "layby-out:" + id);
        jdbc.update("UPDATE pos_laybys SET status = 'COMPLETED', completed_at = now(), sale_transaction_id = ? WHERE id = ? AND tenant_id = ?", sale.id(), id, t.getValue());
        trail.record(t, "POS_LAYBY_COLLECTED", "POS_LAYBY", id, null, Map.of("number", l.number(), "total", l.total(), "saleId", String.valueOf(sale.id())));
        return detail(t, id);
    }

    // ── cancelling ──────────────────────────────────────────────────────────

    @Transactional
    public Detail cancel(TenantId t, UUID userId, String userName, UUID tillId, boolean manager, UUID id, Cancel req) {
        Settings st = requireOn(t);
        Locked l = lock(t, id);
        if (!"ACTIVE".equals(l.status())) throw new BusinessException("This layby is already " + l.status().toLowerCase());
        String reason = req == null ? null : PosLaybyRules.text(req.reason(), 200);
        if (reason == null) throw new BusinessException("Give a reason, up to 200 characters");
        BigDecimal fee = PosLaybyRules.cancelFee(l.total(), l.paid(), st.cancelFeePct(), st.cancelFeeMin());
        BigDecimal refund = l.paid().subtract(fee);
        String method = req.refundMethod() == null ? "CASH" : req.refundMethod();
        if (refund.signum() > 0) {
            String bad = PosLaybyRules.methodProblem(method);
            if (bad == null && !"CASH".equals(method) && (req.refundReference() == null || req.refundReference().isBlank())) bad = "Enter the reference of the card or EFT refund";
            if (bad != null) throw new BusinessException(bad);
        }
        List<Line> lines = detail(t, id).lines();
        pos.releaseStockForLayby(t, lines.stream().map(x -> new PosStockPort.Line(x.catalogueItemId(), x.qty())).toList(), id, l.number(), "Layby cancelled: " + reason, userId);
        if (refund.signum() > 0) {
            UUID payId = UUID.randomUUID();
            UUID session = "CASH".equals(method)
                    ? pos.recordLaybyCash(t, userId, userName, tillId, manager, "PAID_OUT", refund, "Layby refund " + l.number(), "layby:" + payId) : null;
            jdbc.update("INSERT INTO pos_layby_payments (id, tenant_id, layby_id, kind, method, amount, reference, cash_session_id, created_by, created_by_name) VALUES (?,?,?, 'REFUND', ?,?,?,?,?,?)",
                    payId, t.getValue(), id, method, refund, req.refundReference() == null ? null : req.refundReference().trim(), session, userId, userName);
        }
        jdbc.update("UPDATE pos_laybys SET status = 'CANCELLED', cancelled_at = now(), cancel_reason = ?, cancel_fee = ?, refund_amount = ? WHERE id = ? AND tenant_id = ?",
                reason, fee, refund, id, t.getValue());
        trail.record(t, "POS_LAYBY_CANCELLED", "POS_LAYBY", id, null, Map.of("number", l.number(), "paid", l.paid(), "fee", fee, "refund", refund, "reason", reason));
        return detail(t, id);
    }

    // ── helpers ─────────────────────────────────────────────────────────────

    private Settings requireOn(TenantId t) {
        Settings s = settings(t);
        if (!s.enabled()) throw new BusinessException(PosLaybyRules.NOT_ON);
        return s;
    }

    private record Locked(String number, UUID customerId, String customerName, String status, BigDecimal total, BigDecimal paid) {}

    private Locked lock(TenantId t, UUID id) {
        Locked l = jdbc.query("SELECT layby_number, customer_id, customer_name, status, total_amount, paid_amount FROM pos_laybys WHERE id = ? AND tenant_id = ? FOR UPDATE",
                rs -> rs.next() ? new Locked(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getBigDecimal(6)) : null, id, t.getValue());
        if (l == null) throw new NotFoundException("Layby not found");
        return l;
    }
}
