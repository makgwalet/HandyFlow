package za.co.handyflow.platform.accountant.application.internal.documents;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accountant.application.internal.ClientAccessService;
import za.co.handyflow.platform.accountant.application.internal.EngagementLetterService;
import za.co.handyflow.platform.accountant.application.internal.EngagementRules;
import za.co.handyflow.platform.accountant.application.internal.GroupStatementService;
import za.co.handyflow.platform.accountant.application.internal.TaxDocumentService;
import za.co.handyflow.platform.accountant.application.internal.documents.AccDocModels.*;
import za.co.handyflow.platform.accountant.domain.model.AccClient;
import za.co.handyflow.platform.accountant.domain.model.AccPaymentReceived;
import za.co.handyflow.platform.accountant.domain.model.AccountantProfile;
import za.co.handyflow.platform.accountant.domain.model.FeeNote;
import za.co.handyflow.platform.accountant.domain.model.FeeNoteLine;
import za.co.handyflow.platform.accountant.domain.model.TimeEntry;
import za.co.handyflow.platform.accountant.domain.repository.AccClientRepository;
import za.co.handyflow.platform.accountant.domain.repository.AccPaymentReceivedRepository;
import za.co.handyflow.platform.accountant.domain.repository.AccountantProfileRepository;
import za.co.handyflow.platform.accountant.domain.repository.FeeNoteRepository;
import za.co.handyflow.platform.accountant.domain.repository.TimeEntryRepository;
import za.co.handyflow.platform.accountant.dto.PracticeServiceDtos.LetterResponse;
import za.co.handyflow.platform.accountant.dto.PracticeServiceDtos.LetterText;
import za.co.handyflow.platform.accountant.dto.TrialBalanceResponse;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentFormat;
import za.co.handyflow.platform.shared.document.DocumentRenderer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Loads what each Accountant document needs, builds it with {@link AccountantDocuments} and prints it through the
 * platform's shared OpenHTMLtoPDF renderer. Replaces the OpenPDF fee-note generator.
 *
 * <p>Every method checks the caller's access to the client (the portal entry point is given entities its own grant
 * check already resolved). Documents are rendered on request and not stored; issued tax invoices and credit notes are
 * printed from their immutable records, so a reprint always shows what was issued.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountantDocumentService {

    static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");

    public record Pdf(String fileName, byte[] bytes) {}

    private final DocumentRenderer renderer;
    private final TenantFacade tenants;
    private final JdbcTemplate jdbc;
    private final ClientAccessService access;
    private final AccountantProfileRepository profiles;
    private final AccClientRepository clients;
    private final FeeNoteRepository feeNotes;
    private final AccPaymentReceivedRepository payments;
    private final TimeEntryRepository timeEntries;
    private final TaxDocumentService taxDocuments;
    private final EngagementLetterService letters;
    private final GroupStatementService groupStatements;

    // ── fee note / invoice / tax invoice ──────────────────────────────────────

    @Transactional(readOnly = true)
    public Pdf feeNote(TenantId tenantId, UUID feeNoteId) {
        FeeNote fn = feeNotes.findByTenantIdAndId(tenantId.getValue(), feeNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("FeeNote", feeNoteId.toString()));
        access.require(tenantId, fn.getClientId());
        AccClient client = client(tenantId.getValue(), fn.getClientId());
        return feeNote(tenantId.getValue(), fn, client);
    }

    /** For callers that already resolved and checked the fee note and client (the client portal). */
    @Transactional(readOnly = true)
    public Pdf feeNote(UUID tenant, FeeNote fn, AccClient client) {
        Ctx c = ctx(tenant);
        List<AccDocModels.Payment> paid = payments.findByFeeNoteId(fn.getId()).stream()
                .filter(p -> tenant.equals(p.getTenantId()))
                .sorted(Comparator.comparing(AccPaymentReceived::getPaymentDate).thenComparing(AccPaymentReceived::getCreatedAt))
                .map(p -> new AccDocModels.Payment(p.getPaymentDate(), p.getPaymentMethod(), p.getReference(), p.getAmount()))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        // Credits against this fee note (CR- numbers) take off what is owed exactly like a payment, so the balance matches the ledger.
        paid.addAll(jdbc.query("SELECT credit_date, credit_number, amount FROM acc_fee_note_credits WHERE tenant_id = ? AND fee_note_id = ? ORDER BY credit_date, created_at",
                (rs, i) -> new AccDocModels.Payment(rs.getDate(1).toLocalDate(), AccDocRules.CREDIT_METHOD, rs.getString(2), rs.getBigDecimal(3)), tenant, fn.getId()));
        paid.sort(Comparator.comparing(AccDocModels.Payment::date));
        Optional<TaxDocumentService.Doc> ti = taxDocuments.taxInvoiceFor(tenant, fn.getId());
        Invoice in = new Invoice(fn.getInvoiceNumber(), fn.getStatus(), fn.getInvoiceDate(), fn.getDueDate(), clientOf(client),
                items(tenant, fn), fn.getSubtotal(), fn.getVatAmount(), fn.getTotal(), paid, fn.getNotes(),
                taxDocuments.practiceVatRegistered(tenant), false,
                ti.map(TaxDocumentService.Doc::number).orElse(null), ti.map(TaxDocumentService.Doc::issueDate).orElse(null), today());
        if (fn.getVatAmount() != null && fn.getVatAmount().signum() > 0 && !in.practiceVatRegistered())
            log.warn("[Accountant] Fee note {} charges VAT but the practice has not confirmed its VAT registration; printed as Invoice", fn.getInvoiceNumber());
        return print(AccountantDocuments.invoice(in, c.firm(), c.brand()), AccDocRules.fileName(fn.getInvoiceNumber(), client.getTradingName()));
    }

    private List<Item> items(UUID tenant, FeeNote fn) {
        List<Item> out = new ArrayList<>();
        for (FeeNoteLine l : fn.getLines().stream().sorted(Comparator.comparingInt(FeeNoteLine::getLineOrder)).toList()) {
            String detail = null, unit = null;
            if (l.getTimeEntryId() != null) {
                Optional<TimeEntry> te = timeEntries.findByTenantIdAndId(tenant, l.getTimeEntryId());
                if (te.isPresent()) {
                    unit = "h";
                    detail = DocumentFormat.shortDate(te.get().getEntryDate())
                            + (AccDocKit.blank(te.get().getPractitionerName()) ? "" : " · " + te.get().getPractitionerName().trim());
                }
            }
            out.add(new Item(l.getDescription(), detail, l.getQuantity(), unit, l.getUnitPrice(), l.getVatRate(), l.getAmount()));
        }
        return out;
    }

    // ── tax invoice and credit note (from the immutable register) ─────────────

    @Transactional(readOnly = true)
    public Pdf taxDocument(TenantId tenantId, UUID documentId) {
        TaxDocumentService.Doc d = taxDocuments.document(tenantId, documentId);
        Ctx c = ctx(tenantId.getValue());
        Client recipient = new Client(d.recipientName(), null, null, null, d.recipientVatNumber(), splitAddress(d.recipientAddress()), null);
        List<Item> items = d.lines().stream()
                .map(l -> new Item(l.description(), null, l.quantity(), null, l.unitPrice(), l.vatRate(), l.amount())).toList();
        if ("CREDIT_NOTE".equals(d.type())) {
            TaxDocumentService.Doc original = taxDocuments.document(tenantId, d.originalDocumentId());
            Party supplier = new Party(d.supplierName(), splitAddress(d.supplierAddress()),
                    AccDocKit.blank(d.supplierVatNumber()) ? List.of() : List.of(new Fact("VAT no.", d.supplierVatNumber())));
            CreditNote cn = new CreditNote(d.number(), d.issueDate(), original.number(), original.issueDate(), d.reason(),
                    supplier, recipient, items, d.subtotal(), d.vatAmount(), d.total());
            return print(AccountantDocuments.creditNote(cn, c.firm(), c.brand()), AccDocRules.fileName(d.number(), d.recipientName()));
        }
        // A tax invoice prints the supplier exactly as recorded on the day it was issued.
        Firm asIssued = new Firm(d.supplierName(), null, c.firm().registrationNumber(), d.supplierVatNumber(), c.firm().practiceNumber(),
                splitAddress(d.supplierAddress()), c.firm().phone(), c.firm().email(), c.firm().bankName(), c.firm().bankAccountHolder(),
                c.firm().bankAccountNumber(), c.firm().bankBranchCode(), null);
        Invoice in = new Invoice(d.number(), "ISSUED", d.issueDate(), null, recipient, items, d.subtotal(), d.vatAmount(), d.total(),
                List.of(), null, true, true, null, null, today());
        return print(AccountantDocuments.invoice(in, asIssued, c.brand()), AccDocRules.fileName(d.number(), d.recipientName()));
    }

    // ── client statement ──────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Pdf statement(TenantId tenantId, UUID clientId, LocalDate from, LocalDate to) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        AccClient client = client(t, clientId);
        LocalDate end = to == null ? today() : to;
        LocalDate start = from == null ? end.minusMonths(3).withDayOfMonth(1) : from;
        if (start.isAfter(end)) throw new HandyFlowException("The statement start date is after its end date.", HttpStatus.BAD_REQUEST, "BAD_PERIOD");

        record Fn(UUID id, String number, LocalDate date, LocalDate due, BigDecimal total) {}
        record Pay(UUID feeNoteId, String number, LocalDate date, String method, String reference, BigDecimal amount) {}
        List<Fn> notes = jdbc.query("""
                SELECT id, invoice_number, invoice_date, due_date, total FROM acc_fee_notes
                 WHERE tenant_id = ? AND client_id = ? AND status NOT IN ('DRAFT', 'CANCELLED', 'WRITTEN_OFF') AND invoice_date <= ?
                 ORDER BY invoice_date, invoice_number""",
                (rs, i) -> new Fn(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getDate(4).toLocalDate(), rs.getBigDecimal(5)),
                t, clientId, java.sql.Date.valueOf(end));
        List<Pay> pays = jdbc.query("""
                SELECT p.fee_note_id, f.invoice_number, p.payment_date, p.payment_method, p.reference, p.amount
                  FROM acc_payments_received p JOIN acc_fee_notes f ON f.id = p.fee_note_id AND f.tenant_id = p.tenant_id
                 WHERE p.tenant_id = ? AND f.client_id = ? AND f.status NOT IN ('DRAFT', 'CANCELLED', 'WRITTEN_OFF') AND p.payment_date <= ?
                 UNION ALL
                SELECT c.fee_note_id, f.invoice_number, c.credit_date, 'CREDIT', c.credit_number, c.amount
                  FROM acc_fee_note_credits c JOIN acc_fee_notes f ON f.id = c.fee_note_id AND f.tenant_id = c.tenant_id
                 WHERE c.tenant_id = ? AND f.client_id = ? AND f.status NOT IN ('DRAFT', 'CANCELLED', 'WRITTEN_OFF') AND c.credit_date <= ?
                 ORDER BY 3, 5""",
                (rs, i) -> new Pay(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5), rs.getBigDecimal(6)),
                t, clientId, java.sql.Date.valueOf(end), t, clientId, java.sql.Date.valueOf(end));

        BigDecimal opening = BigDecimal.ZERO;
        List<StatementLine> lines = new ArrayList<>();
        record Dated(LocalDate date, int order, StatementLine line) {}
        List<Dated> dated = new ArrayList<>();
        for (Fn f : notes) {
            if (f.date().isBefore(start)) opening = opening.add(f.total());
            else dated.add(new Dated(f.date(), 0, new StatementLine(f.date(), f.number(), "Fee note", f.total(), null)));
        }
        for (Pay p : pays) {
            if (p.date().isBefore(start)) opening = opening.subtract(p.amount());
            else if (AccDocRules.CREDIT_METHOD.equals(p.method()))
                dated.add(new Dated(p.date(), 1, new StatementLine(p.date(), p.reference(), "Credit note — " + p.number(), null, p.amount())));
            else dated.add(new Dated(p.date(), 1, new StatementLine(p.date(), AccDocKit.blank(p.reference()) ? AccountantDocuments.methodLabel(p.method()) : p.reference(),
                    "Payment received — " + p.number() + ", thank you", null, p.amount())));
        }
        dated.sort(Comparator.comparing(Dated::date).thenComparingInt(Dated::order));
        for (Dated d : dated) lines.add(d.line());

        List<OpenItem> open = new ArrayList<>();
        for (Fn f : notes) {
            BigDecimal paid = pays.stream().filter(p -> p.feeNoteId().equals(f.id())).map(Pay::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
            if (AccDocRules.balance(f.total(), paid).signum() > 0) open.add(new OpenItem(f.number(), f.date(), f.due(), f.total(), paid));
        }
        Ctx c = ctx(t);
        Statement st = new Statement(clientOf(client), accountCode(client), end, start, end, opening, lines, open);
        return print(AccountantDocuments.statement(st, c.firm(), c.brand()),
                AccDocRules.fileName("Statement " + end, client.getTradingName()));
    }

    // ── group statement ───────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Pdf groupStatement(TenantId tenantId, UUID groupId) {
        LocalDate today = today();
        GroupStatementService.Statement s = groupStatements.statement(tenantId, groupId, today);
        List<GroupMember> members = new ArrayList<>();
        for (GroupStatementService.MemberStatement m : s.members())
            members.add(new GroupMember(m.clientName(), m.lines().stream()
                    .map(l -> new OpenItem(l.invoiceNumber(), l.invoiceDate(), l.dueDate(), l.total(), l.paid().add(l.credited()))).toList()));
        Ctx c = ctx(tenantId.getValue());
        GroupStatement gs = new GroupStatement(s.groupName(), today, members, s.someClientsHidden());
        return print(AccountantDocuments.groupStatement(gs, c.firm(), c.brand()), AccDocRules.fileName("Group statement " + today, s.groupName()));
    }

    // ── receipt ───────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Pdf receipt(TenantId tenantId, UUID paymentId) {
        UUID t = tenantId.getValue();
        AccPaymentReceived p = payments.findById(paymentId).filter(x -> t.equals(x.getTenantId()))
                .orElseThrow(() -> new ResourceNotFoundException("Payment", paymentId.toString()));
        access.require(tenantId, p.getClientId());
        FeeNote fn = feeNotes.findByTenantIdAndId(t, p.getFeeNoteId())
                .orElseThrow(() -> new ResourceNotFoundException("FeeNote", p.getFeeNoteId().toString()));
        List<AccPaymentReceived> all = payments.findByFeeNoteId(fn.getId()).stream()
                .filter(x -> t.equals(x.getTenantId()))
                .sorted(Comparator.comparing(AccPaymentReceived::getPaymentDate).thenComparing(AccPaymentReceived::getCreatedAt)).toList();
        int ordinal = 1;
        BigDecimal before = BigDecimal.ZERO;
        for (AccPaymentReceived x : all) {
            if (x.getId().equals(p.getId())) break;
            before = before.add(x.getAmount());
            ordinal++;
        }
        AccClient client = client(t, p.getClientId());
        Ctx c = ctx(t);
        String number = AccDocRules.receiptNumber(fn.getInvoiceNumber(), ordinal);
        Receipt r = new Receipt(number, clientOf(client), p.getPaymentDate(), p.getPaymentMethod(), p.getReference(), p.getAmount(),
                fn.getInvoiceNumber(), fn.getInvoiceDate(), fn.getTotal(), before, p.getRecordedByName());
        return print(AccountantDocuments.receipt(r, c.firm(), c.brand()), AccDocRules.fileName(number, client.getTradingName()));
    }

    // ── engagement letter ─────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Pdf engagementLetter(TenantId tenantId, UUID letterId) {
        LetterResponse l = letters.letter(tenantId, letterId);
        LetterText text = letters.text(tenantId, letterId);
        AccClient client = client(tenantId.getValue(), l.clientId());
        LocalDate on = l.sentAt() == null ? today() : l.sentAt().atZone(SAST).toLocalDate();
        Letter in = new Letter(clientOf(client), l.version(), l.title(), l.status(), text.text(), on,
                l.acceptedByName(), l.acceptedMethod(), l.acceptedOn(), l.declineReason());
        Ctx c = ctx(tenantId.getValue());
        return print(AccountantDocuments.engagementLetter(in, c.firm(), c.brand()),
                AccDocRules.fileName("Engagement letter EL-" + l.version(), client.getTradingName()));
    }

    // ── trial balance ─────────────────────────────────────────────────────────

    /** {@code tb} comes from {@code AccountantService.getTrialBalance}, which already checked access to the client. */
    @Transactional(readOnly = true)
    public Pdf trialBalance(TenantId tenantId, UUID clientId, TrialBalanceResponse tb, boolean hideZeroLines) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        AccClient client = client(t, clientId);
        int fy = EngagementRules.financialYearOf(client.getYearEndMonth(), tb.periodYear(), tb.periodMonth());
        String label = "Year ending " + DocumentFormat.date(EngagementRules.end(client.getYearEndMonth(), fy));
        YearState ys = jdbc.query("""
                SELECT e.status, TRIM(COALESCE(p.first_name, '') || ' ' || COALESCE(p.last_name, '')), e.prepared_at,
                       TRIM(COALESCE(r.first_name, '') || ' ' || COALESCE(r.last_name, '')), e.reviewed_at,
                       TRIM(COALESCE(s.first_name, '') || ' ' || COALESCE(s.last_name, '')), e.signed_at
                  FROM acc_engagements e
                  LEFT JOIN users p ON p.id = e.prepared_by LEFT JOIN users r ON r.id = e.reviewed_by LEFT JOIN users s ON s.id = e.signed_by
                 WHERE e.tenant_id = ? AND e.client_id = ? AND e.financial_year = ?""",
                (rs, i) -> new YearState(label, rs.getString(1), rs.getString(2), day(rs.getTimestamp(3)),
                        rs.getString(4), day(rs.getTimestamp(5)), rs.getString(6), day(rs.getTimestamp(7))),
                t, clientId, fy).stream().findFirst().orElse(new YearState(label, "OPEN", null, null, null, null, null, null));
        List<TbLine> lines = tb.lines().stream().map(l -> new TbLine(l.accountCode(), l.accountName(), l.accountType(),
                l.openingBalance(), l.periodDebits(), l.periodCredits(), l.closingBalance())).toList();
        Ctx c = ctx(t);
        TrialBalance in = new TrialBalance(clientOf(client), tb.periodYear(), tb.periodMonth(), ys, lines, hideZeroLines, today());
        return print(AccountantDocuments.trialBalance(in, c.firm(), c.brand()),
                AccDocRules.fileName(String.format(Locale.ROOT, "Trial balance %d-%02d", tb.periodYear(), tb.periodMonth()), client.getTradingName()));
    }

    // ── shared ────────────────────────────────────────────────────────────────

    private record Ctx(Firm firm, DocumentBranding brand) {}

    /** The practice as it appears on paper: the accountant profile first, the company settings (bank, logo, colour) behind it. */
    private Ctx ctx(UUID tenant) {
        TenantId tid = TenantId.of(tenant);
        TenantDetails td = tenants.findTenantDetails(tid).orElse(null);
        AccountantProfile p = profiles.findByTenantIdRaw(tenant).orElse(null);
        String name = p != null && !AccDocKit.blank(p.getFirmName()) ? p.getFirmName().trim() : td == null ? "Practice" : td.companyName();
        List<String> address = p != null ? address(p.getAddressStreet(), p.getAddressSuburb(), p.getAddressCity(), p.getAddressPostalCode()) : List.of();
        if (address.isEmpty() && td != null && td.address() != null) {
            Map<String, String> a = td.address();
            address = address(a.get("street"), a.get("suburb"), a.get("city"), a.get("postalCode"));
        }
        String phone = p != null && !AccDocKit.blank(p.getContactPhone()) ? p.getContactPhone() : td == null ? null : td.phone();
        String email = td != null && !AccDocKit.blank(td.billingEmail()) ? td.billingEmail()
                : p != null && !AccDocKit.blank(p.getContactEmail()) ? p.getContactEmail() : td == null ? null : td.email();
        String vat = p != null && !AccDocKit.blank(p.getVatNumber()) ? p.getVatNumber() : td == null ? null : td.vatNumber();
        Firm firm = new Firm(name, null, p == null ? null : p.getRegistrationNumber(), vat, p == null ? null : p.getPracticeNumber(),
                address, phone, email,
                td == null ? null : td.bankName(), name, td == null ? null : td.bankAccount(), td == null ? null : td.bankBranch(),
                td == null ? null : td.paymentTerms());
        DocumentBranding brand = DocumentBranding.of(name, tenants.findBrandColor(tid).orElse(null), td == null ? null : td.logoUrl(), null, true);
        return new Ctx(firm, brand);
    }

    private AccClient client(UUID tenant, UUID clientId) {
        AccClient c = clients.findById(clientId).filter(x -> tenant.equals(x.getTenantId().getValue()))
                .orElseThrow(() -> new ResourceNotFoundException("Client", clientId.toString()));
        return c;
    }

    static Client clientOf(AccClient c) {
        String legal = AccDocKit.blank(c.getRegisteredName()) ? c.getTradingName() : c.getRegisteredName();
        return new Client(legal, c.getTradingName(), c.getRegistrationNumber(), c.getTaxReferenceNumber(), c.getVatNumber(),
                address(c.getAddressStreet(), c.getAddressSuburb(), c.getAddressCity(), c.getAddressPostalCode()), c.getContactEmail());
    }

    static List<String> address(String street, String suburb, String city, String postal) {
        List<String> out = new ArrayList<>();
        if (!AccDocKit.blank(street)) out.addAll(street.trim().lines().map(String::trim).filter(s -> !s.isEmpty()).toList());
        if (!AccDocKit.blank(suburb)) out.add(suburb.trim());
        String last = (AccDocKit.blank(city) ? "" : city.trim()) + (AccDocKit.blank(postal) ? "" : (AccDocKit.blank(city) ? "" : ", ") + postal.trim());
        if (!last.isBlank()) out.add(last);
        return out;
    }

    /** Tax documents store the address as one comma-joined line; print it over a few lines again. */
    static List<String> splitAddress(String joined) {
        if (AccDocKit.blank(joined)) return List.of();
        List<String> parts = new ArrayList<>(List.of(joined.split("\\s*,\\s*")));
        // Keep "City, 0001" together on the last line.
        if (parts.size() >= 2 && parts.get(parts.size() - 1).matches("\\d{4}")) {
            String postal = parts.remove(parts.size() - 1);
            parts.set(parts.size() - 1, parts.get(parts.size() - 1) + ", " + postal);
        }
        return parts;
    }

    /** A short, stable account code for statements and remittances: four letters of the trading name and four of the id. */
    static String accountCode(AccClient c) {
        String letters = (c.getTradingName() == null ? "" : c.getTradingName()).toUpperCase(Locale.ROOT).replaceAll("[^A-Z]", "");
        if (letters.length() < 2) letters = "CLNT";
        return (letters.length() > 4 ? letters.substring(0, 4) : letters) + "-" + c.getId().toString().substring(0, 4).toUpperCase(Locale.ROOT);
    }

    private Pdf print(String html, String fileName) {
        return new Pdf(fileName, renderer.pdf(AccountantDocuments.TEMPLATE, Map.of("html", html)));
    }

    private static LocalDate today() { return LocalDate.now(SAST); }

    private static LocalDate day(java.sql.Timestamp ts) { return ts == null ? null : ts.toInstant().atZone(SAST).toLocalDate(); }
}
