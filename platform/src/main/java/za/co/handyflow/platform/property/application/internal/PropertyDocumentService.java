package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.Alloc;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.Landlord;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.Lessee;
import za.co.handyflow.platform.property.application.internal.LedgerService.LeaseRow;
import za.co.handyflow.platform.property.dto.DepositDtos.NoticeResponse;
import za.co.handyflow.platform.property.dto.LedgerDtos.LedgerResponse;
import za.co.handyflow.platform.property.dto.LedgerDtos.TxRow;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Property PDFs (PR-4): tenant statement, receipt, invoice, deposit statement, notices and the arrears report. This class gathers the
 * facts; the words and sums are in {@link PropertyDocBuilder} and the layout is in resources/documents/property-*.html. Nothing is stored:
 * every PDF is built fresh from the ledger, and the footer fingerprint lets a reader tell if a printed copy was changed.
 */
@Service
@RequiredArgsConstructor
public class PropertyDocumentService {

    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final DepositService deposits;
    private final NoticeService notices;
    private final TenantFacade tenantFacade;
    private final HtmlPdfDocumentRenderer renderer;
    private final PropertyOwnerService owners;
    private final PropertyInspectionService inspections;

    // ── Documents ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public byte[] statementPdf(TenantId tenantId, UUID leaseId, LocalDate from, LocalDate to) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        LocalDate today = LocalDate.now(SA);
        LocalDate end = to != null ? to : today;
        LocalDate start = from != null ? from : end.minusMonths(3).withDayOfMonth(1);
        if (start.isAfter(end)) throw new HandyFlowException("The start date must be before the end date.", HttpStatus.BAD_REQUEST, "DATE_RANGE");
        LedgerResponse led = ledger.ledger(tenantId, leaseId);
        var doc = PropertyDocBuilder.statement(landlord(tenantId), lessee(lease), led.rows(), start, end, ledger.settings(tenantId).graceDays(), today,
                ledger.depositHeld(leaseId), led.credit(), Instant.now());
        return render("property-statement", doc, tenantId);
    }

    @Transactional(readOnly = true)
    public byte[] receiptPdf(TenantId tenantId, UUID leaseId, UUID receiptId) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        List<Map<String, Object>> r = jdbc.queryForList("""
                SELECT tx_date, amount, method, reference FROM lease_transactions
                 WHERE id = ? AND lease_id = ? AND tenant_id = ? AND tx_type = 'RECEIPT' AND reversed = FALSE
                """, receiptId, leaseId, tenantId.getValue());
        if (r.isEmpty()) throw new ResourceNotFoundException("Receipt", receiptId.toString());
        Map<String, Object> m = r.get(0);
        BigDecimal amount = (BigDecimal) m.get("amount");
        List<Alloc> allocs = jdbc.query("""
                SELECT c.invoice_number, c.description, c.due_date, c.amount AS charge, a.amount AS paid,
                       c.amount - COALESCE((SELECT sum(x.amount) FROM lease_allocations x WHERE x.charge_id = c.id AND x.reversed = FALSE), 0) AS owing
                  FROM lease_allocations a JOIN lease_transactions c ON c.id = a.charge_id
                 WHERE a.receipt_id = ? AND a.reversed = FALSE ORDER BY c.due_date, c.created_at
                """, (rs, i) -> new Alloc(rs.getString(1), rs.getString(2), rs.getDate(3) == null ? null : rs.getDate(3).toLocalDate(),
                rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getBigDecimal(6)), receiptId);
        BigDecimal matched = allocs.stream().map(Alloc::paidNow).reduce(BigDecimal.ZERO, BigDecimal::add);
        LedgerResponse led = ledger.ledger(tenantId, leaseId);
        var doc = PropertyDocBuilder.receipt(landlord(tenantId), lessee(lease), receiptId, LocalDate.parse(String.valueOf(m.get("tx_date"))), amount,
                (String) m.get("method"), (String) m.get("reference"), allocs, amount.subtract(matched).max(BigDecimal.ZERO), led.balance(), Instant.now());
        return render("property-receipt", doc, tenantId);
    }

    @Transactional(readOnly = true)
    public byte[] invoicePdf(TenantId tenantId, UUID leaseId, UUID chargeId) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        TxRow row = ledger.ledger(tenantId, leaseId).rows().stream().filter(x -> x.id().equals(chargeId) && "CHARGE".equals(x.type()))
                .findFirst().orElseThrow(() -> new ResourceNotFoundException("Charge", chargeId.toString()));
        if (row.reversed()) throw new HandyFlowException("This charge was reversed, so there is no invoice to print.", HttpStatus.CONFLICT, "CHARGE_REVERSED");
        Integer[] period = jdbc.query("SELECT period_year, period_month FROM lease_transactions WHERE id = ?",
                (rs, i) -> new Integer[]{(Integer) rs.getObject(1), (Integer) rs.getObject(2)}, chargeId).stream().findFirst().orElse(new Integer[]{null, null});
        String label = period[0] == null ? "" : java.time.Month.of(period[1]).getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH) + " " + period[0];
        var doc = PropertyDocBuilder.invoice(landlord(tenantId), lessee(lease), null, row, label, lease.unitLabel(), Instant.now());
        return render("property-tax-invoice", doc, tenantId);
    }

    @Transactional(readOnly = true)
    public byte[] ownerStatementPdf(TenantId tenantId, UUID statementId) {
        var doc = PropertyDocBuilder.ownerStatement(landlord(tenantId), owners.pdfInput(tenantId, statementId), Instant.now());
        return render("property-owner-statement", doc, tenantId);
    }

    @Transactional(readOnly = true)
    public byte[] inspectionPdf(TenantId tenantId, UUID unitId, UUID inspectionId) {
        var doc = PropertyDocBuilder.inspection(landlord(tenantId), inspections.pdfInput(tenantId, unitId, inspectionId), Instant.now());
        return render("property-inspection-report", doc, tenantId);
    }

    /** The lease agreement or amendment, unsigned, part signed or executed (PR-16). The content is what was hashed and signed. */
    @Transactional(readOnly = true)
    public byte[] leaseDocumentPdf(TenantId tenantId, za.co.handyflow.platform.property.application.document.LeaseDocBuilder.LeaseContent content,
                                   List<za.co.handyflow.platform.property.application.document.LeaseDocBuilder.SignerView> signers, String contentHash, boolean executed) {
        var doc = za.co.handyflow.platform.property.application.document.LeaseDocBuilder.build(landlord(tenantId), content, signers, contentHash, executed, Instant.now());
        return render("property-lease-agreement", doc, tenantId);
    }

    @Transactional(readOnly = true)
    public byte[] depositPdf(TenantId tenantId, UUID leaseId) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        var doc = PropertyDocBuilder.deposit(landlord(tenantId), lessee(lease), deposits.statement(tenantId, leaseId, LocalDate.now(SA)), Instant.now());
        return render("property-deposit-statement", doc, tenantId);
    }

    @Transactional(readOnly = true)
    public byte[] noticePdf(TenantId tenantId, UUID leaseId, UUID noticeId) {
        LeaseRow lease = ledger.lease(tenantId, leaseId);
        NoticeResponse n = notices.notices(tenantId, leaseId).stream().filter(x -> x.id().equals(noticeId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Notice", noticeId.toString()));
        Landlord l = landlord(tenantId);
        Lessee t = lessee(lease);
        var doc = switch (n.type()) {
            case "CPA_EXPIRY" -> PropertyDocBuilder.expiryNotice(l, t, n, n.termEnd(), lease.rent(), null, Instant.now());
            case "BREACH" -> PropertyDocBuilder.breachNotice(l, t, n, Instant.now());
            default -> throw new HandyFlowException("There is no printed form for this kind of notice yet.", HttpStatus.BAD_REQUEST, "NO_FORM");
        };
        return render("property-notice", doc, tenantId);
    }

    @Transactional(readOnly = true)
    public byte[] arrearsPdf(TenantId tenantId) {
        LocalDate today = LocalDate.now(SA);
        var doc = PropertyDocBuilder.arrears(landlord(tenantId), ledger.arrears(tenantId, today), today, Instant.now());
        return render("property-report", doc, tenantId);
    }

    // ── Gathering ───────────────────────────────────────────────────────────

    private byte[] render(String template, Object doc, TenantId tenantId) {
        Landlord l = landlord(tenantId);
        return renderer.pdf(template, Map.of("doc", doc, "co", l.company(), "brand", branding(tenantId, l)));
    }

    private DocumentBranding branding(TenantId tenantId, Landlord l) {
        String color = tenantFacade.findBrandColor(tenantId).orElse(null);
        String logo = tenantFacade.findTenantDetails(tenantId).map(TenantDetails::logoUrl).orElse(null);
        return DocumentBranding.of(l.name(), color, logo, null, false);
    }

    /** The landlord is the company on the account: its name, address, VAT number and bank account. */
    Landlord landlord(TenantId tenantId) {
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        if (t == null) return new Landlord("Landlord", null, List.of(), null, null, null, null, null, null);
        List<String> lines = new ArrayList<>();
        Map<String, String> a = t.address();
        if (a != null) {
            String street = join(a.get("street"), a.get("suburb"));
            if (!street.isEmpty()) lines.add(street);
            String city = join(a.get("city"), a.get("postalCode"));
            if (!city.isEmpty()) lines.add(city);
        }
        String contact = join(t.phone(), t.email());
        if (!contact.isEmpty()) lines.add(contact);
        String name = t.companyName() == null || t.companyName().isBlank() ? "Landlord" : t.companyName();
        return new Landlord(name, null, lines, t.vatNumber(), t.bankName(), name, t.bankAccount(), t.bankBranch(),
                "Questions about this document? " + (contact.isEmpty() ? "Contact " + name + "." : "Contact " + name + " on " + contact.replace(", ", " or ") + "."));
    }

    private Lessee lessee(LeaseRow lease) {
        return new Lessee(lease.lessee(), lease.unitLabel(), PropertyDocBuilder.shortRef(lease.id()), List.of(lease.unitLabel()));
    }

    private static String join(String a, String b) {
        List<String> p = new ArrayList<>();
        if (a != null && !a.isBlank()) p.add(a.trim());
        if (b != null && !b.isBlank()) p.add(b.trim());
        return String.join(", ", p);
    }

    /** A download name with nothing a header or file system dislikes. */
    public static String fileName(String prefix, String what) {
        return (prefix + " " + (what == null ? "" : what)).replaceAll("[^A-Za-z0-9 ._-]", "").trim() + ".pdf";
    }
}
