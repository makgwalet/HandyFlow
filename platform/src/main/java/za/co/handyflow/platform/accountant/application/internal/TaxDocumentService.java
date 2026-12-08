package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accountant.application.internal.TaxInvoiceRules.Line;
import za.co.handyflow.platform.accountant.application.internal.TaxInvoiceRules.Party;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.*;

/**
 * VAT tax invoices (issued from a fee note) and credit notes. Off until the practice confirms it is VAT registered, has a
 * valid VAT number and an approved VAT_INVOICE rule set. Issued documents are immutable. Tax invoices do not post to the
 * ledger (the fee note already did); credit notes are not yet posted either and say so.
 */
@Service
@RequiredArgsConstructor
public class TaxDocumentService {

    public record Settings(boolean vatRegistered, boolean enabled, String confirmationNote, LocalDate confirmedOn,
                           String supplierVatNumber, boolean ruleSetApproved, List<String> problems, boolean canIssue) {}
    public record DocLine(String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal vatRate, BigDecimal amount) {}
    public record Doc(UUID id, UUID clientId, String type, String number, LocalDate issueDate, UUID feeNoteId, UUID originalDocumentId,
                      String supplierName, String supplierVatNumber, String supplierAddress, String recipientName, String recipientVatNumber,
                      String recipientAddress, BigDecimal subtotal, BigDecimal vatAmount, BigDecimal total, String reason, String ledgerEffect,
                      List<DocLine> lines) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;
    private final TaxRuleService rules;
    private final AccountantPostingService posting;

    @Transactional(readOnly = true)
    public Settings settings(TenantId tenantId, LocalDate today) {
        UUID t = tenantId.getValue();
        boolean[] flags = {false, false};
        String[] note = {null};
        LocalDate[] on = {null};
        jdbc.query("SELECT vat_registered, tax_invoices_enabled, confirmation_note, confirmed_at FROM acc_billing_settings WHERE tenant_id = ?", rs -> {
            flags[0] = rs.getBoolean(1); flags[1] = rs.getBoolean(2); note[0] = rs.getString(3);
            if (rs.getTimestamp(4) != null) on[0] = rs.getTimestamp(4).toLocalDateTime().toLocalDate();
        }, t);
        String vat = supplier(t).vatNumber();
        boolean approved = rules.approvedAndInForce(tenantId, "VAT_INVOICE", today);
        List<String> problems = TaxInvoiceRules.gateProblems(flags[0], flags[1], vat, approved);
        return new Settings(flags[0], flags[1], note[0], on[0], vat, approved, problems, problems.isEmpty());
    }

    /** Confirms registration and switches issuing on or off. Switching on is refused while anything in the gate is missing. */
    @Transactional
    public Settings update(TenantId tenantId, boolean vatRegistered, boolean enabled, String note, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        if (enabled) {
            if (note == null || note.isBlank()) throw new HandyFlowException("Say who confirmed the VAT registration and how (for example the VAT registration certificate).", HttpStatus.BAD_REQUEST, "NOTE_REQUIRED");
            List<String> problems = TaxInvoiceRules.gateProblems(vatRegistered, true, supplier(t).vatNumber(), rules.approvedAndInForce(tenantId, "VAT_INVOICE", today));
            if (!problems.isEmpty()) throw new HandyFlowException("Tax invoices cannot be switched on yet: " + String.join(" ", problems), HttpStatus.CONFLICT, "GATE_CLOSED");
        }
        jdbc.update("""
                INSERT INTO acc_billing_settings (tenant_id, vat_registered, tax_invoices_enabled, confirmation_note, confirmed_by, confirmed_at)
                VALUES (?, ?, ?, ?, ?, now())
                ON CONFLICT (tenant_id) DO UPDATE SET vat_registered = EXCLUDED.vat_registered, tax_invoices_enabled = EXCLUDED.tax_invoices_enabled,
                    confirmation_note = EXCLUDED.confirmation_note, confirmed_by = EXCLUDED.confirmed_by, confirmed_at = now()""",
                t, vatRegistered, enabled, note == null ? null : note.trim(), by);
        return settings(tenantId, today);
    }

    @Transactional
    public Doc issueFromFeeNote(TenantId tenantId, UUID feeNoteId, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        requireOpen(tenantId, today);
        UUID clientId = access.clientOfFeeNote(tenantId, feeNoteId);
        access.require(tenantId, clientId);
        Object[] fn = new Object[6];   // status, invoice date, subtotal, vat, total, client id
        jdbc.query("SELECT status, invoice_date, subtotal, vat_amount, total, client_id FROM acc_fee_notes WHERE id = ? AND tenant_id = ?", rs -> {
            fn[0] = rs.getString(1); fn[1] = rs.getDate(2).toLocalDate(); fn[2] = rs.getBigDecimal(3); fn[3] = rs.getBigDecimal(4); fn[4] = rs.getBigDecimal(5); fn[5] = rs.getObject(6, UUID.class);
        }, feeNoteId, t);
        if (fn[0] == null) throw new ResourceNotFoundException("Fee note", feeNoteId.toString());
        String status = (String) fn[0];
        if (java.util.Set.of("DRAFT", "WRITTEN_OFF", "CANCELLED", "CREDITED").contains(status)) throw new HandyFlowException("A " + status.toLowerCase().replace('_', ' ') + " fee note cannot be turned into a tax invoice.", HttpStatus.CONFLICT, "BAD_FEE_NOTE");
        Integer already = jdbc.queryForObject("SELECT COUNT(*) FROM acc_tax_documents WHERE tenant_id = ? AND fee_note_id = ? AND doc_type = 'TAX_INVOICE'", Integer.class, t, feeNoteId);
        if (already != null && already > 0) throw new HandyFlowException("A tax invoice has already been issued for this fee note.", HttpStatus.CONFLICT, "ALREADY_ISSUED");

        List<DocLine> lines = new ArrayList<>();
        jdbc.query("SELECT description, quantity, unit_price, vat_rate, amount FROM acc_fee_note_lines WHERE fee_note_id = ? ORDER BY line_order", rs -> {
            lines.add(new DocLine(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5)));
        }, feeNoteId);
        Party sup = supplier(t), rec = recipient(t, (UUID) fn[5]);
        BigDecimal subtotal = (BigDecimal) fn[2], vat = (BigDecimal) fn[3], total = (BigDecimal) fn[4];
        List<String> problems = TaxInvoiceRules.invoiceProblems(sup, rec, (LocalDate) fn[1], today,
                lines.stream().map(l -> new Line(l.description(), l.quantity(), l.unitPrice(), l.vatRate(), l.amount())).toList(), subtotal, vat, total);
        if (!problems.isEmpty()) throw new HandyFlowException("This fee note cannot be issued as a tax invoice: " + String.join(" ", problems), HttpStatus.BAD_REQUEST, "INVALID_TAX_INVOICE");

        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO acc_tax_documents (id, tenant_id, client_id, doc_type, doc_number, issue_date, fee_note_id, supplier_name, supplier_vat_number, supplier_address,
                    recipient_name, recipient_vat_number, recipient_address, subtotal, vat_amount, total, ledger_effect, issued_by)
                VALUES (?, ?, ?, 'TAX_INVOICE', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'FEE_NOTE', ?)""",
                id, t, fn[5], nextNumber(t, "TAX_INVOICE"), Date.valueOf(today), feeNoteId, sup.name(), sup.vatNumber().trim(), sup.address(),
                rec.name(), blank(rec.vatNumber()) ? null : rec.vatNumber().trim(), rec.address(), subtotal, vat, total, by);
        int order = 0;
        for (DocLine l : lines)
            jdbc.update("INSERT INTO acc_tax_document_lines (document_id, line_order, description, quantity, unit_price, vat_rate, amount) VALUES (?,?,?,?,?,?,?)",
                    id, order++, l.description(), l.quantity(), l.unitPrice(), l.vatRate(), l.amount());
        return get(t, id);
    }

    /**
     * Issues the fee note AS the tax invoice, at the moment it is sent: one document, one number (the next gap-free
     * tax invoice number, which also becomes the fee note's number), dated the fee note date. Refuses, with reasons,
     * when the note could not stand as a valid tax invoice (missing addresses, lines that do not add up, ...).
     * Returns the number, or null when tax invoices are not switched on (the fee note stays a plain fee note).
     */
    @Transactional
    public String issueOnSend(TenantId tenantId, UUID feeNoteId, UUID clientId, LocalDate invoiceDate,
                              BigDecimal subtotal, BigDecimal vat, BigDecimal total, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        if (!settings(tenantId, today).canIssue()) return null;
        List<DocLine> lines = new ArrayList<>();
        jdbc.query("SELECT description, quantity, unit_price, vat_rate, amount FROM acc_fee_note_lines WHERE fee_note_id = ? ORDER BY line_order", rs -> {
            lines.add(new DocLine(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5)));
        }, feeNoteId);
        Party sup = supplier(t), rec = recipient(t, clientId);
        List<String> problems = TaxInvoiceRules.invoiceProblems(sup, rec, invoiceDate, today,
                lines.stream().map(l -> new Line(l.description(), l.quantity(), l.unitPrice(), l.vatRate(), l.amount())).toList(), subtotal, vat, total);
        if (!problems.isEmpty())
            throw new HandyFlowException("This fee note cannot be sent as a tax invoice yet: " + String.join(" ", problems), HttpStatus.BAD_REQUEST, "INVALID_TAX_INVOICE");
        String number = nextNumber(t, "TAX_INVOICE");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO acc_tax_documents (id, tenant_id, client_id, doc_type, doc_number, issue_date, fee_note_id, supplier_name, supplier_vat_number, supplier_address,
                    recipient_name, recipient_vat_number, recipient_address, subtotal, vat_amount, total, ledger_effect, issued_by)
                VALUES (?, ?, ?, 'TAX_INVOICE', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'FEE_NOTE', ?)""",
                id, t, clientId, number, Date.valueOf(invoiceDate), feeNoteId, sup.name(), sup.vatNumber().trim(), sup.address(),
                rec.name(), blank(rec.vatNumber()) ? null : rec.vatNumber().trim(), rec.address(), subtotal, vat, total, by);
        int order = 0;
        for (DocLine l : lines)
            jdbc.update("INSERT INTO acc_tax_document_lines (document_id, line_order, description, quantity, unit_price, vat_rate, amount) VALUES (?,?,?,?,?,?,?)",
                    id, order++, l.description(), l.quantity(), l.unitPrice(), l.vatRate(), l.amount());
        return number;
    }

    @Transactional
    public Doc issueCreditNote(TenantId tenantId, UUID invoiceId, BigDecimal subtotal, BigDecimal vat, String reason, UUID by, LocalDate today) {
        UUID t = tenantId.getValue();
        requireOpen(tenantId, today);
        Doc inv = get(t, invoiceId);
        if (!"TAX_INVOICE".equals(inv.type())) throw new HandyFlowException("A credit note can only be issued against a tax invoice.", HttpStatus.BAD_REQUEST, "NOT_AN_INVOICE");
        access.require(tenantId, inv.clientId());
        BigDecimal[] credited = {BigDecimal.ZERO, BigDecimal.ZERO};
        jdbc.query("SELECT COALESCE(SUM(subtotal), 0), COALESCE(SUM(vat_amount), 0) FROM acc_tax_documents WHERE tenant_id = ? AND original_document_id = ?",
                rs -> { credited[0] = rs.getBigDecimal(1); credited[1] = rs.getBigDecimal(2); }, t, invoiceId);
        List<String> problems = TaxInvoiceRules.creditProblems(inv.subtotal(), inv.vatAmount(), credited[0], credited[1], subtotal, vat, reason);
        if (!problems.isEmpty()) throw new HandyFlowException("The credit note cannot be issued: " + String.join(" ", problems), HttpStatus.BAD_REQUEST, "INVALID_CREDIT_NOTE");

        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO acc_tax_documents (id, tenant_id, client_id, doc_type, doc_number, issue_date, original_document_id, supplier_name, supplier_vat_number, supplier_address,
                    recipient_name, recipient_vat_number, recipient_address, subtotal, vat_amount, total, reason, ledger_effect, issued_by)
                VALUES (?, ?, ?, 'CREDIT_NOTE', ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'POSTED', ?)""",
                id, t, inv.clientId(), nextNumber(t, "CREDIT_NOTE"), Date.valueOf(today), invoiceId, inv.supplierName(), inv.supplierVatNumber(), inv.supplierAddress(),
                inv.recipientName(), inv.recipientVatNumber(), inv.recipientAddress(), subtotal, vat, subtotal.add(vat), reason.trim(), by);
        jdbc.update("INSERT INTO acc_tax_document_lines (document_id, line_order, description, quantity, unit_price, vat_rate, amount) VALUES (?,?,?,?,?,?,?)",
                id, 0, "Credit against " + inv.number() + ": " + reason.trim(), BigDecimal.ONE, subtotal, subtotal.signum() == 0 ? BigDecimal.ZERO : vat.multiply(BigDecimal.valueOf(100)).divide(subtotal, 2, java.math.RoundingMode.HALF_UP), subtotal);
        // The credit takes the amount off what the client owes, and reaches the ledger on the credit note's own date.
        BigDecimal creditTotal = subtotal.add(vat);
        if (inv.feeNoteId() != null) {
            jdbc.update("""
                    UPDATE acc_fee_notes SET credited_amount = credited_amount + ?,
                           status = CASE WHEN status IN ('SENT','PARTIAL','OVERDUE')
                                          AND total - amount_paid - (credited_amount + ?) <= 0
                                         THEN (CASE WHEN amount_paid > 0 THEN 'PAID' ELSE 'CREDITED' END)
                                         WHEN status = 'SENT' THEN 'PARTIAL'
                                         ELSE status END,
                           updated_at = now()
                     WHERE id = ? AND tenant_id = ?""", creditTotal, creditTotal, inv.feeNoteId(), t);
        }
        posting.postCreditNote(tenantId, id, jdbc.queryForObject("SELECT doc_number FROM acc_tax_documents WHERE id = ? AND tenant_id = ?", String.class, id, t),
                subtotal, vat, creditTotal, today);
        return get(t, id);
    }

    @Transactional(readOnly = true)
    public List<Doc> forClient(TenantId tenantId, UUID clientId) {
        access.require(tenantId, clientId);
        List<UUID> ids = jdbc.query("SELECT id FROM acc_tax_documents WHERE tenant_id = ? AND client_id = ? ORDER BY issued_at DESC",
                (rs, i) -> rs.getObject(1, UUID.class), tenantId.getValue(), clientId);
        List<Doc> out = new ArrayList<>();
        for (UUID docId : ids) out.add(get(tenantId.getValue(), docId));
        return out;
    }

    /** One tax invoice or credit note, after the caller's access to its client is checked. */
    @Transactional(readOnly = true)
    public Doc document(TenantId tenantId, UUID id) {
        Doc doc = get(tenantId.getValue(), id);
        access.require(tenantId, doc.clientId());
        return doc;
    }

    /** The tax invoice issued for a fee note, if there is one (number and issue date). */
    @Transactional(readOnly = true)
    public java.util.Optional<Doc> taxInvoiceFor(UUID tenant, UUID feeNoteId) {
        List<UUID> ids = jdbc.query("SELECT id FROM acc_tax_documents WHERE tenant_id = ? AND fee_note_id = ? AND doc_type = 'TAX_INVOICE'",
                (rs, i) -> rs.getObject(1, UUID.class), tenant, feeNoteId);
        return ids.isEmpty() ? java.util.Optional.empty() : java.util.Optional.of(get(tenant, ids.get(0)));
    }

    /** Whether the practice has confirmed it is VAT registered (the first condition of the tax-invoice gate). */
    @Transactional(readOnly = true)
    public boolean practiceVatRegistered(UUID tenant) {
        List<Boolean> r = jdbc.query("SELECT vat_registered FROM acc_billing_settings WHERE tenant_id = ?", (rs, i) -> rs.getBoolean(1), tenant);
        return !r.isEmpty() && Boolean.TRUE.equals(r.get(0));
    }

    private void requireOpen(TenantId tenantId, LocalDate today) {
        Settings s = settings(tenantId, today);
        if (!s.canIssue()) throw new HandyFlowException("Tax invoices are not switched on: " + String.join(" ", s.problems()), HttpStatus.CONFLICT, "GATE_CLOSED");
    }

    /** Gap-free: the counter row is locked and incremented inside the issuing transaction, so a failed issue gives the number back. */
    private String nextNumber(UUID tenant, String type) {
        jdbc.update("INSERT INTO acc_tax_document_sequences (tenant_id, doc_type, last_seq) VALUES (?, ?, 0) ON CONFLICT (tenant_id, doc_type) DO NOTHING", tenant, type);
        Integer seq = jdbc.queryForObject("UPDATE acc_tax_document_sequences SET last_seq = last_seq + 1 WHERE tenant_id = ? AND doc_type = ? RETURNING last_seq", Integer.class, tenant, type);
        return TaxInvoiceRules.number(type, seq == null ? 1 : seq);
    }

    private Party supplier(UUID tenant) {
        Party[] p = {new Party(null, null, null)};
        jdbc.query("SELECT firm_name, vat_number, address_street, address_suburb, address_city, address_province, address_postal_code FROM accountant_profiles WHERE tenant_id = ?",
                rs -> { p[0] = new Party(rs.getString(1), join(rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7)), rs.getString(2)); }, tenant);
        return p[0];
    }

    private Party recipient(UUID tenant, UUID clientId) {
        Party[] p = {new Party(null, null, null)};
        jdbc.query("SELECT COALESCE(NULLIF(registered_name, ''), trading_name), vat_number, address_street, address_suburb, address_city, address_province, address_postal_code FROM acc_clients WHERE id = ? AND tenant_id = ?",
                rs -> { p[0] = new Party(rs.getString(1), join(rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7)), rs.getString(2)); }, clientId, tenant);
        return p[0];
    }

    private static String join(String... parts) {
        StringJoiner j = new StringJoiner(", ");
        for (String s : parts) if (s != null && !s.isBlank()) j.add(s.trim());
        return j.toString();
    }

    private Doc get(UUID tenant, UUID id) {
        List<DocLine> lines = jdbc.query("SELECT description, quantity, unit_price, vat_rate, amount FROM acc_tax_document_lines WHERE document_id = ? ORDER BY line_order",
                (rs, i) -> new DocLine(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), rs.getBigDecimal(5)), id);
        List<Doc> docs = jdbc.query("""
                SELECT id, client_id, doc_type, doc_number, issue_date, fee_note_id, original_document_id, supplier_name, supplier_vat_number, supplier_address,
                       recipient_name, recipient_vat_number, recipient_address, subtotal, vat_amount, total, reason, ledger_effect
                  FROM acc_tax_documents WHERE id = ? AND tenant_id = ?""",
                (rs, i) -> new Doc(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getDate(5).toLocalDate(),
                        rs.getObject(6, UUID.class), rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11),
                        rs.getString(12), rs.getString(13), rs.getBigDecimal(14), rs.getBigDecimal(15), rs.getBigDecimal(16), rs.getString(17), rs.getString(18), lines),
                id, tenant);
        if (docs.isEmpty()) throw new ResourceNotFoundException("Tax document", id.toString());
        return docs.get(0);
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
