package za.co.handyflow.platform.invoicing.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantNumberingFacade;
import za.co.handyflow.platform.invoicing.ReceiptRecordedEvent;
import za.co.handyflow.platform.invoicing.domain.model.Invoice;
import za.co.handyflow.platform.invoicing.domain.repository.InvoiceRepository;
import za.co.handyflow.platform.invoicing.dto.ReceiptDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.SeparationOfDutiesChecker;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Money received from customers, how it settles invoices, and customer credit (finance patch F8, 2026-10-14).
 * <p>
 * A receipt is posted to the ledger once, when it is recorded (ReceiptRecordedEvent: Dr bank, Cr Accounts Receivable).
 * Allocating it to invoices, now or later, only changes which invoices are settled. Credit from a credit note (the part
 * beyond what its invoice still owed) is a receipt too, with no money and no posting: the credit note already posted.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReceiptService {

    private final JdbcTemplate jdbc;
    private final InvoiceRepository invoiceRepo;
    private final TenantNumberingFacade numbering;
    private final ApplicationEventPublisher events;
    private final SeparationOfDutiesChecker duties;

    // The company's own calendar (field-injected so hand-built services in tests keep their constructors).
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.shared.BusinessCalendar calendar;

    private LocalDate today(TenantId tenantId) { return za.co.handyflow.platform.shared.BusinessCalendar.todayOf(calendar, tenantId); }


    /** Whoever holds this can ask for a refund and can approve one a colleague asked for. */
    static final String REFUND_PERMISSION = "INVOICE_REFUND";

    // ── Recording money ───────────────────────────────────────────────────────

    /** Money from a customer, settling the invoices given (or the oldest first), with the rest kept as their credit. */
    @Transactional
    public ReceiptResponse receive(TenantId tenantId, ReceiveMoneyRequest req, UUID by) {
        if (req == null || req.customerId() == null)
            throw bad("Choose the customer the money came from", "CUSTOMER_REQUIRED");
        BigDecimal amount = positive(req.amount());
        LocalDate on = receivedOn(tenantId, req.receivedOn());
        List<Invoice> open = invoiceRepo.findOpenForCustomer(tenantId, req.customerId());
        List<ReceiptRules.Allocation> allocations = req.allocations() != null && !req.allocations().isEmpty()
                ? toAllocations(req.allocations())
                : Boolean.TRUE.equals(req.autoAllocate())
                    ? ReceiptRules.oldestFirst(amount, open.stream().map(i -> new ReceiptRules.Open(i.getId(), i.getBalanceDue())).toList())
                    : List.of();
        requireAllocatable(allocations, amount, open);

        UUID id = insert(tenantId, req.customerId(), "PAYMENT", null, amount, on, req.method(), req.reference(),
                req.bankAccountId(), req.notes(), by);
        String applied = apply(tenantId, id, allocations, open, on, by);
        publish(tenantId, id, req.customerId(), amount, req.bankAccountId(), on, req.reference(), applied);
        return get(tenantId, id);
    }

    /**
     * A payment recorded against one invoice (the invoice's own Record payment). For a customer, anything above what the
     * invoice owes stays on their account; a walk-in invoice cannot hold credit, so it is refused.
     */
    @Transactional
    public ReceiptResponse receiveForInvoice(TenantId tenantId, Invoice invoice, BigDecimal amountPaid, String method,
                                             String reference, UUID bankAccountId, Instant paidAt, UUID by) {
        BigDecimal amount = positive(amountPaid);
        BigDecimal owed = invoice.getBalanceDue();
        if (invoice.getCustomerId() == null && amount.compareTo(owed.add(new BigDecimal("0.005"))) > 0)
            throw bad("That is more than the R " + owed + " still owing, and a walk-in client has no account to hold the rest",
                    "MORE_THAN_OWING");
        LocalDate on = paidAt != null ? paidAt.atZone(za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId)).toLocalDate() : today(tenantId);
        UUID id = insert(tenantId, invoice.getCustomerId(), "PAYMENT", null, amount, on, method, reference, bankAccountId, null, by);
        BigDecimal toInvoice = ReceiptRules.money(amount.min(owed));
        String applied = "";
        if (toInvoice.signum() > 0) {
            invoice.allocatePayment(toInvoice, paidAt != null ? paidAt : Instant.now());
            invoiceRepo.save(invoice);
            insertAllocation(tenantId, id, invoice.getId(), toInvoice, by);
            applied = invoice.getInvoiceNumber();
        }
        publish(tenantId, id, invoice.getCustomerId(), amount, bankAccountId, on, reference, applied);
        return get(tenantId, id);
    }

    /** Uses a receipt's remaining credit to settle more of the same customer's invoices. */
    @Transactional
    public ReceiptResponse allocate(TenantId tenantId, UUID receiptId, AllocateRequest req, UUID by) {
        Row r = row(tenantId, receiptId, true);
        if (r.customerId == null) throw bad("This receipt has no customer account to use", "NO_CUSTOMER");
        List<ReceiptRules.Allocation> allocations = toAllocations(req != null ? req.allocations() : null);
        if (allocations.isEmpty()) throw bad("Say which invoices to settle and how much", "NOTHING_TO_ALLOCATE");
        List<Invoice> open = invoiceRepo.findOpenForCustomer(tenantId, r.customerId);
        requireAllocatable(allocations, r.amount.subtract(r.allocated), open);
        apply(tenantId, receiptId, allocations, open, today(tenantId), by);
        log.info("[Invoicing] Receipt {} allocated to {} invoice(s) by={}", r.number, allocations.size(), by);
        return get(tenantId, receiptId);
    }

    /** Puts the part of a credit note beyond what its invoice still owed on the customer's account (no posting). */
    @Transactional
    public UUID creditFromCreditNote(TenantId tenantId, UUID customerId, UUID creditNoteId, String creditNoteNumber,
                                     BigDecimal amount, UUID by) {
        // Finance patch F9: a walk-in client's credit (no customer) is kept too, against the credit note, to be refunded.
        if (amount == null || amount.signum() <= 0) return null;
        return insert(tenantId, customerId, "CREDIT_NOTE", creditNoteId, ReceiptRules.money(amount), today(tenantId), null,
                creditNoteNumber, null, "From credit note " + creditNoteNumber, by);
    }

    // ── Reading ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public ReceiptResponse get(TenantId tenantId, UUID id) {
        return views(tenantId, List.of(row(tenantId, id, false))).get(0);
    }

    /** Receipts with what they settled and what was paid back, in the order given: two queries, however many receipts there are. */
    private List<ReceiptResponse> views(TenantId tenantId, List<Row> rows) {
        if (rows.isEmpty()) return List.of();
        String ids = rows.stream().map(r -> r.id().toString()).collect(Collectors.joining(","));
        Map<UUID, List<AllocationResponse>> allocations = new HashMap<>();
        jdbc.query("""
                SELECT a.invoice_id, i.invoice_number, a.amount, a.allocated_at, a.receipt_id
                  FROM receipt_allocations a JOIN invoices i ON i.id = a.invoice_id
                 WHERE a.receipt_id = ANY(string_to_array(?, ',')::uuid[]) AND a.tenant_id = ? ORDER BY a.allocated_at""",
                rs -> {
                    allocations.computeIfAbsent(rs.getObject(5, UUID.class), k -> new ArrayList<>()).add(new AllocationResponse(
                            rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getTimestamp(4).toInstant()));
                }, ids, tenantId.getValue());
        Map<UUID, List<RefundResponse>> refunds = new HashMap<>();
        jdbc.query("""
                SELECT id, refund_number, amount, refunded_on, bank_account_id, reference, reason, created_at,
                       status, created_by, decided_by, rejection_reason, receipt_id
                  FROM customer_refunds WHERE receipt_id = ANY(string_to_array(?, ',')::uuid[]) AND tenant_id = ? ORDER BY created_at""",
                rs -> {
                    refunds.computeIfAbsent(rs.getObject(13, UUID.class), k -> new ArrayList<>()).add(new RefundResponse(
                            rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getDate(4).toLocalDate(),
                            rs.getObject(5, UUID.class), rs.getString(6), rs.getString(7), rs.getTimestamp(8).toInstant(), rs.getString(9),
                            rs.getObject(10, UUID.class), rs.getObject(11, UUID.class), rs.getString(12)));
                }, ids, tenantId.getValue());
        return rows.stream().map(r -> r.toResponse(allocations.getOrDefault(r.id(), List.of()), refunds.getOrDefault(r.id(), List.of()))).toList();
    }

    /**
     * Pays (part of) a receipt's remaining credit back to the customer (finance patch F9): from a bank account, with a
     * reason; posted as Dr Accounts Receivable, Cr the bank (RefundIssuedEvent). Works for a walk-in client's credit too.
     */
    @Transactional
    public ReceiptResponse refund(TenantId tenantId, UUID receiptId, RefundRequest req, UUID by) {
        Row r = row(tenantId, receiptId, true);
        BigDecimal available = r.amount.subtract(r.allocated);
        String problem = ReceiptRules.refundProblem(req != null ? req.amount() : null, available,
                req != null && req.bankAccountId() != null, req != null ? req.reason() : null);
        if (problem != null) throw bad(problem, "REFUND_REFUSED");
        LocalDate on = receivedOn(tenantId, req.refundedOn());
        BigDecimal amount = ReceiptRules.money(req.amount());
        UUID id = UUID.randomUUID();
        String number = numbering.next(tenantId, "REFUND", "RF");
        // Maker/checker: money going out needs a second authorised person. When nobody else could approve it
        // (a one-person business), it is issued now and the exception is written to the audit trail.
        boolean needsSecondPerson = by != null && duties.otherHolders(tenantId, REFUND_PERMISSION, by) > 0;
        jdbc.update("""
                INSERT INTO customer_refunds (id, tenant_id, refund_number, receipt_id, customer_id, amount, refunded_on,
                                              bank_account_id, reference, reason, created_by, status)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, tenantId.getValue(), number, receiptId, r.customerId, amount, Date.valueOf(on), req.bankAccountId(),
                trim(req.reference(), 100), trim(req.reason(), 500), by, needsSecondPerson ? "PENDING" : "ISSUED");
        int updated = jdbc.update("UPDATE customer_receipts SET allocated = allocated + ? WHERE id = ? AND tenant_id = ? AND allocated + ? <= amount",
                amount, receiptId, tenantId.getValue(), amount);
        if (updated != 1) throw bad("This credit has already been used or refunded", "OVER_ALLOCATED");
        if (needsSecondPerson) {
            // The credit is held back (allocated above) so it cannot be refunded or used twice; nothing is posted yet.
            log.warn("[Invoicing] Refund {} R {} from receipt {} customer={} tenant={} asked for by={} waits for a second approver",
                    number, amount, r.number, r.customerId, tenantId, by);
            return get(tenantId, receiptId);
        }
        if (by != null) {
            duties.recordSoleException(tenantId, by, REFUND_PERMISSION, "REFUND", id,
                    "issued a refund with no second person able to approve it");
        }
        events.publishEvent(za.co.handyflow.platform.invoicing.RefundIssuedEvent.of(tenantId, id, number, r.number,
                r.customerId, amount, req.bankAccountId(), on, trim(req.reference(), 100)));
        log.warn("[Invoicing] Refund {} R {} from receipt {} customer={} tenant={} by={} reason={}",
                number, amount, r.number, r.customerId, tenantId, by, req.reason());
        return get(tenantId, receiptId);
    }

    /** Refunds waiting for a second person, oldest first. */
    @Transactional(readOnly = true)
    public List<PendingRefundResponse> pendingRefunds(TenantId tenantId) {
        return jdbc.query("""
                SELECT f.id, f.refund_number, f.receipt_id, r.receipt_number, f.amount, f.reason, f.created_by,
                       trim(coalesce(u.first_name, '') || ' ' || coalesce(u.last_name, '')), f.created_at
                  FROM customer_refunds f
                  JOIN customer_receipts r ON r.id = f.receipt_id
                  LEFT JOIN users u ON u.id = f.created_by
                 WHERE f.tenant_id = ? AND f.status = 'PENDING' ORDER BY f.created_at""",
                (rs, n) -> new PendingRefundResponse(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class),
                        rs.getString(4), rs.getBigDecimal(5), rs.getString(6), rs.getObject(7, UUID.class), rs.getString(8),
                        rs.getTimestamp(9).toInstant()), tenantId.getValue());
    }

    /** A refund waiting for its second person. */
    private record PendingRefund(UUID id, String number, UUID receiptId, String receiptNumber, UUID customerId, BigDecimal amount,
                                 LocalDate refundedOn, UUID bankAccountId, String reference, UUID requestedBy) {}

    private PendingRefund pendingRefund(TenantId tenantId, UUID refundId) {
        PendingRefund f = jdbc.query("""
                SELECT f.id, f.refund_number, f.receipt_id, r.receipt_number, f.customer_id, f.amount, f.refunded_on,
                       f.bank_account_id, f.reference, f.created_by, f.status
                  FROM customer_refunds f JOIN customer_receipts r ON r.id = f.receipt_id
                 WHERE f.id = ? AND f.tenant_id = ? FOR UPDATE OF f""",
                (rs, n) -> new Object[] {
                        new PendingRefund(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4),
                                rs.getObject(5, UUID.class), rs.getBigDecimal(6), rs.getDate(7).toLocalDate(),
                                rs.getObject(8, UUID.class), rs.getString(9), rs.getObject(10, UUID.class)),
                        rs.getString(11) },
                refundId, tenantId.getValue()).stream().findFirst()
                .map(o -> {
                    if (!"PENDING".equals(o[1])) throw bad("This refund has already been decided", "REFUND_DECIDED");
                    return (PendingRefund) o[0];
                })
                .orElseThrow(() -> new ResourceNotFoundException("Refund", refundId.toString()));
        return f;
    }

    /**
     * The second person approves: the refund is issued and posted (Dr Accounts Receivable, Cr the bank). Refused when
     * the approver is the person who asked for it and someone else could have approved; when nobody else holds the
     * permission any more, it is allowed and written to the audit trail.
     */
    @Transactional
    public ReceiptResponse approveRefund(TenantId tenantId, UUID refundId, UUID by) {
        PendingRefund f = pendingRefund(tenantId, refundId);
        duties.require(tenantId, REFUND_PERMISSION, f.requestedBy(), by,
                "A refund has to be approved by someone other than the person who asked for it",
                "REFUND", refundId, "approved a refund they asked for themselves");
        int updated = jdbc.update("""
                UPDATE customer_refunds SET status = 'ISSUED', decided_by = ?, decided_at = now()
                 WHERE id = ? AND tenant_id = ? AND status = 'PENDING'""", by, refundId, tenantId.getValue());
        if (updated != 1) throw bad("This refund has already been decided", "REFUND_DECIDED");
        events.publishEvent(za.co.handyflow.platform.invoicing.RefundIssuedEvent.of(tenantId, f.id(), f.number(), f.receiptNumber(),
                f.customerId(), f.amount(), f.bankAccountId(), f.refundedOn(), f.reference()));
        log.warn("[Invoicing] Refund {} R {} approved by={} (asked for by={}) tenant={}", f.number(), f.amount(), by, f.requestedBy(), tenantId);
        return get(tenantId, f.receiptId());
    }

    /** Declines a refund (any holder may, including the person who asked, to withdraw it); the held credit is released. */
    @Transactional
    public ReceiptResponse rejectRefund(TenantId tenantId, UUID refundId, UUID by, String reason) {
        PendingRefund f = pendingRefund(tenantId, refundId);
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty()) throw bad("Say why the refund is not being paid", "REASON_REQUIRED");
        int updated = jdbc.update("""
                UPDATE customer_refunds SET status = 'REJECTED', decided_by = ?, decided_at = now(), rejection_reason = ?
                 WHERE id = ? AND tenant_id = ? AND status = 'PENDING'""", by, trim(why, 500), refundId, tenantId.getValue());
        if (updated != 1) throw bad("This refund has already been decided", "REFUND_DECIDED");
        jdbc.update("UPDATE customer_receipts SET allocated = allocated - ? WHERE id = ? AND tenant_id = ? AND allocated >= ?",
                f.amount(), f.receiptId(), tenantId.getValue(), f.amount());
        log.warn("[Invoicing] Refund {} R {} rejected by={} tenant={} reason={}", f.number(), f.amount(), by, tenantId, why);
        return get(tenantId, f.receiptId());
    }

    /** Credit that came from this invoice's credit notes (finance patch F9): where a walk-in client's credit is found. */
    @Transactional(readOnly = true)
    public List<ReceiptResponse> creditFromInvoice(TenantId tenantId, UUID invoiceId) {
        return views(tenantId, jdbc.query(ROW + " JOIN credit_notes cn ON cn.id = r.source_id WHERE r.tenant_id = ? AND r.kind = 'CREDIT_NOTE' AND cn.invoice_id = ? ORDER BY r.created_at",
                ReceiptService::toRow, tenantId.getValue(), invoiceId));
    }

    @Transactional(readOnly = true)
    public List<ReceiptResponse> forCustomer(TenantId tenantId, UUID customerId) {
        return views(tenantId, jdbc.query(ROW + " WHERE r.tenant_id = ? AND r.customer_id = ? ORDER BY r.received_on DESC, r.created_at DESC LIMIT 200",
                ReceiptService::toRow, tenantId.getValue(), customerId));
    }

    /** What a customer owes, their open invoices (oldest first) and the credit they have to use. */
    @Transactional(readOnly = true)
    public CustomerAccount account(TenantId tenantId, UUID customerId) {
        List<OpenInvoice> open = invoiceRepo.findOpenForCustomer(tenantId, customerId).stream()
                .map(i -> new OpenInvoice(i.getId(), i.getInvoiceNumber(), i.getDueDate(), i.getTotal(), i.getAmountPaid(),
                        i.getCreditedAmount(), i.getBalanceDue(), i.getStatus().name()))
                .filter(o -> o.balanceDue().signum() > 0)
                .toList();
        List<ReceiptResponse> credit = views(tenantId, jdbc.query(ROW + " WHERE r.tenant_id = ? AND r.customer_id = ? AND r.allocated < r.amount ORDER BY r.received_on, r.created_at",
                ReceiptService::toRow, tenantId.getValue(), customerId));
        BigDecimal owed = open.stream().map(OpenInvoice::balanceDue).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal available = credit.stream().map(ReceiptResponse::available).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CustomerAccount(customerId, ReceiptRules.money(owed), ReceiptRules.money(available), open, credit);
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    private void requireAllocatable(List<ReceiptRules.Allocation> allocations, BigDecimal available, List<Invoice> open) {
        Map<UUID, BigDecimal> balances = open.stream().collect(Collectors.toMap(Invoice::getId, Invoice::getBalanceDue, (a, b) -> a));
        String problem = ReceiptRules.allocationProblem(allocations, available, balances);
        if (problem != null) throw bad(problem, "ALLOCATION_REFUSED");
    }

    /** Settles the invoices and records the allocations; returns the invoice numbers settled, for the ledger memo. */
    private String apply(TenantId tenantId, UUID receiptId, List<ReceiptRules.Allocation> allocations, List<Invoice> open,
                         LocalDate on, UUID by) {
        Map<UUID, Invoice> byId = open.stream().collect(Collectors.toMap(Invoice::getId, i -> i, (a, b) -> a));
        List<String> numbers = new ArrayList<>();
        Instant at = on.atStartOfDay(za.co.handyflow.platform.shared.BusinessCalendar.zoneOf(calendar, tenantId)).toInstant();
        for (ReceiptRules.Allocation a : allocations) {
            Invoice inv = byId.get(a.invoiceId());
            inv.allocatePayment(ReceiptRules.money(a.amount()), at);
            invoiceRepo.save(inv);
            insertAllocation(tenantId, receiptId, inv.getId(), ReceiptRules.money(a.amount()), by);
            numbers.add(inv.getInvoiceNumber());
        }
        return String.join(", ", numbers);
    }

    private UUID insert(TenantId tenantId, UUID customerId, String kind, UUID sourceId, BigDecimal amount, LocalDate on,
                        String method, String reference, UUID bankAccountId, String notes, UUID by) {
        UUID id = UUID.randomUUID();
        String number = numbering.next(tenantId, "RECEIPT", "RC");
        jdbc.update("""
                INSERT INTO customer_receipts (id, tenant_id, receipt_number, customer_id, kind, source_id, amount, received_on,
                                               method, reference, bank_account_id, notes, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                id, tenantId.getValue(), number, customerId, kind, sourceId, amount, Date.valueOf(on),
                trim(method, 30), trim(reference, 100), bankAccountId, trim(notes, 500), by);
        log.info("[Invoicing] Receipt {} {} R {} customer={} tenant={} by={}", number, kind, amount, customerId, tenantId, by);
        return id;
    }

    private void insertAllocation(TenantId tenantId, UUID receiptId, UUID invoiceId, BigDecimal amount, UUID by) {
        jdbc.update("INSERT INTO receipt_allocations (tenant_id, receipt_id, invoice_id, amount, allocated_by) VALUES (?, ?, ?, ?, ?)",
                tenantId.getValue(), receiptId, invoiceId, amount, by);
        int updated = jdbc.update("UPDATE customer_receipts SET allocated = allocated + ? WHERE id = ? AND tenant_id = ? AND allocated + ? <= amount",
                amount, receiptId, tenantId.getValue(), amount);
        if (updated != 1) throw bad("This receipt does not have that much credit left", "OVER_ALLOCATED");
    }

    private void publish(TenantId tenantId, UUID receiptId, UUID customerId, BigDecimal amount, UUID bankAccountId,
                         LocalDate on, String reference, String invoiceNumbers) {
        String number = jdbc.queryForObject("SELECT receipt_number FROM customer_receipts WHERE id = ?", String.class, receiptId);
        events.publishEvent(ReceiptRecordedEvent.of(tenantId, receiptId, number, customerId, amount, bankAccountId, on,
                reference, invoiceNumbers));
    }

    private record Row(UUID id, String number, UUID customerId, String kind, BigDecimal amount, BigDecimal allocated,
                       LocalDate receivedOn, String method, String reference, UUID bankAccountId, String notes, Instant createdAt) {
        ReceiptResponse toResponse(List<AllocationResponse> allocations, List<RefundResponse> refunds) {
            return new ReceiptResponse(id, number, customerId, kind, amount, allocated, ReceiptRules.money(amount.subtract(allocated)),
                    receivedOn, method, reference, bankAccountId, notes, createdAt, allocations, refunds);
        }
    }

    private Row row(TenantId tenantId, UUID id, boolean forUpdate) {
        return jdbc.query(ROW + " WHERE r.id = ? AND r.tenant_id = ?" + (forUpdate ? " FOR UPDATE" : ""), ReceiptService::toRow, id, tenantId.getValue()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Receipt", id.toString()));
    }

    private static final String ROW = """
            SELECT r.id, r.receipt_number, r.customer_id, r.kind, r.amount, r.allocated, r.received_on, r.method, r.reference, r.bank_account_id,
                   r.notes, r.created_at FROM customer_receipts r""";

    private static Row toRow(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4),
                rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getDate(7).toLocalDate(), rs.getString(8), rs.getString(9),
                rs.getObject(10, UUID.class), rs.getString(11), rs.getTimestamp(12).toInstant());
    }

    private static List<ReceiptRules.Allocation> toAllocations(List<AllocationInput> in) {
        if (in == null) return List.of();
        return in.stream().map(a -> new ReceiptRules.Allocation(a == null ? null : a.invoiceId(), a == null ? null : a.amount())).toList();
    }

    private static BigDecimal positive(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) throw bad("Enter the amount received", "AMOUNT_REQUIRED");
        return ReceiptRules.money(amount);
    }

    private LocalDate receivedOn(TenantId tenantId, LocalDate d) {
        LocalDate today = today(tenantId);
        LocalDate on = d != null ? d : today;
        if (on.isAfter(today)) throw bad("The date received cannot be in the future", "FUTURE_DATE");
        return on;
    }

    private static String trim(String s, int max) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        return t.length() > max ? t.substring(0, max) : t;
    }

    private static HandyFlowException bad(String message, String code) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, code);
    }
}
