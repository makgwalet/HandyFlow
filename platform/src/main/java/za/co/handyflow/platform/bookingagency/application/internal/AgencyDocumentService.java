package za.co.handyflow.platform.bookingagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.bookingagency.domain.model.AgencyDocumentModel;
import za.co.handyflow.platform.bookingagency.domain.model.AgencyDocumentModel.Customer;
import za.co.handyflow.platform.bookingagency.domain.model.AgencyDocumentModel.Supplier;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyClient;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyInvoice;
import za.co.handyflow.platform.bookingagency.domain.model.BookAgencyProfile;
import za.co.handyflow.platform.bookingagency.domain.model.InvoiceRules;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyClientRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyCreditNoteRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyInvoiceLineRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyInvoiceRepository;
import za.co.handyflow.platform.bookingagency.domain.repository.BookAgencyProfileRepository;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.TenantFacade;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.HtmlPdfDocumentRenderer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The agency's own invoice and statement as PDFs. The words and sums are in {@link AgencyDocumentModel}; the layout is in
 * resources/documents/booking-agency-*.html. This class only gathers the data. The supplier is the agency's profile, falling back
 * to the company name on the account when no profile has been saved yet.
 */
@Service
@RequiredArgsConstructor
public class AgencyDocumentService {

    private static final ZoneId SA = ZoneId.of("Africa/Johannesburg");

    private final BookAgencyInvoiceRepository invoiceRepo;
    private final BookAgencyInvoiceLineRepository lineRepo;
    private final BookAgencyCreditNoteRepository creditRepo;
    private final BookAgencyClientRepository clientRepo;
    private final BookAgencyProfileRepository profileRepo;
    private final TenantFacade tenantFacade;
    private final HtmlPdfDocumentRenderer renderer;

    @Transactional(readOnly = true)
    public byte[] invoicePdf(TenantId tenantId, UUID invoiceId) {
        BookAgencyInvoice inv = invoiceRepo.findByTenantAndId(tenantId.getValue(), invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyInvoice", invoiceId.toString()));
        BookAgencyClient client = client(tenantId, inv.getClientId());
        Supplier supplier = supplier(tenantId, inv);
        List<AgencyDocumentModel.LineFact> lines = lineRepo.findByInvoice(invoiceId).stream()
                .map(l -> new AgencyDocumentModel.LineFact(l.getDescription(), l.getUnit(), l.getQuantity(), l.getUnitPrice(), l.getAmount(), l.getVatType(), l.getVatRate())).toList();
        var doc = AgencyDocumentModel.invoice(new AgencyDocumentModel.InvoiceFacts(inv.getInvoiceNumber(), inv.getDescription(), inv.getInvoiceDate(), inv.getDueDate(),
                inv.getPeriodStart(), inv.getPeriodEnd(), inv.getSubtotal(), inv.getVatAmount(), inv.getTotal(), inv.getAmountPaid(), inv.getStatus(), inv.getVoidReason(), lines, inv.netCredit()),
                supplier, customer(client));
        return renderer.pdf("booking-agency-invoice", Map.of("doc", doc, "brand", branding(tenantId, supplier)));
    }

    @Transactional(readOnly = true)
    public byte[] creditNotePdf(TenantId tenantId, UUID creditNoteId) {
        var note = creditRepo.findByTenantAndId(tenantId.getValue(), creditNoteId)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyCreditNote", creditNoteId.toString()));
        BookAgencyInvoice inv = invoiceRepo.findByTenantAndId(tenantId.getValue(), note.getInvoiceId())
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyInvoice", note.getInvoiceId().toString()));
        BookAgencyClient client = client(tenantId, note.getClientId());
        Supplier supplier = supplier(tenantId, inv);
        var doc = AgencyDocumentModel.creditNote(new AgencyDocumentModel.CreditFacts(note.getCreditNumber(), note.getIssueDate(), inv.getInvoiceNumber(), inv.getInvoiceDate(),
                note.getReason(), note.getSubtotal(), note.getVatAmount(), note.getTotal()), supplier, customer(client));
        return renderer.pdf("booking-agency-credit-note", Map.of("doc", doc, "brand", branding(tenantId, supplier)));
    }

    @Transactional(readOnly = true)
    public byte[] statementPdf(TenantId tenantId, UUID clientId, LocalDate asOf) {
        BookAgencyClient client = client(tenantId, clientId);
        Supplier supplier = supplier(tenantId);
        LocalDate today = asOf != null ? asOf : LocalDate.now(SA);
        Map<String, BigDecimal> buckets = new LinkedHashMap<>();
        for (String b : List.of("CURRENT", "D1_30", "D31_60", "D61_90", "D90_PLUS")) buckets.put(b, BigDecimal.ZERO);
        List<AgencyDocumentModel.OpenInvoice> open = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (BookAgencyInvoice inv : statementInvoices(clientId)) {
            BigDecimal balance = inv.balance();
            open.add(new AgencyDocumentModel.OpenInvoice(inv.getInvoiceNumber(), inv.getInvoiceDate(), inv.getDueDate(), inv.getTotal(), inv.getAmountPaid().add(inv.netCredit()), balance,
                    Math.max(0, InvoiceRules.daysOverdue(inv.getDueDate(), today))));
            buckets.merge(InvoiceRules.bucket(inv.getDueDate(), today), balance, BigDecimal::add);
            total = total.add(balance);
        }
        var doc = AgencyDocumentModel.statement(today, open, buckets, total, supplier, customer(client));
        return renderer.pdf("booking-agency-statement", Map.of("doc", doc, "brand", branding(tenantId, supplier)));
    }

    /** Invoices still owed, then invoices holding credit on account (a negative balance), for a statement. */
    private List<BookAgencyInvoice> statementInvoices(UUID clientId) {
        List<BookAgencyInvoice> all = new ArrayList<>(invoiceRepo.findOpenByClient(clientId));
        all.addAll(invoiceRepo.findHoldingCredit(clientId));
        return all;
    }

    /** The agency's name, reply address and bank line, for the invoice email. */
    public record AgencyIdentity(String name, String email, String bankLine) {}

    @Transactional(readOnly = true)
    public AgencyIdentity identity(TenantId tenantId) {
        Supplier s = supplier(tenantId);
        List<String> bits = new ArrayList<>();
        if (s.bankName() != null && !s.bankName().isBlank()) bits.add(s.bankName());
        if (s.bankAccountNumber() != null && !s.bankAccountNumber().isBlank()) bits.add("account " + s.bankAccountNumber());
        if (s.bankBranchCode() != null && !s.bankBranchCode().isBlank()) bits.add("branch " + s.bankBranchCode());
        return new AgencyIdentity(s.name(), s.email(), bits.isEmpty() ? null : String.join(", ", bits));
    }

    /** A readable download name with nothing a header or file system dislikes. */
    public static String fileName(String prefix, String number) {
        String clean = (prefix + " " + (number == null ? "" : number)).replaceAll("[^A-Za-z0-9 ._-]", "").trim();
        return clean + ".pdf";
    }

    private BookAgencyClient client(TenantId tenantId, UUID clientId) {
        return clientRepo.findActiveById(tenantId.getValue(), clientId)
                .orElseThrow(() -> new ResourceNotFoundException("BookAgencyClient", clientId.toString()));
    }

    private static Customer customer(BookAgencyClient c) {
        return new Customer(c.getTradingName(), c.getContactName(), c.getContactEmail(), c.getContactPhone());
    }

    /** An invoice made with the company's VAT setting shows the number from the company's details; the agency's own field is for the older ones. */
    private Supplier supplier(TenantId tenantId, BookAgencyInvoice inv) {
        Supplier s = supplier(tenantId);
        if (inv.getVatType() == null) return s;
        String number = "NOT_REGISTERED".equals(inv.getVatType()) ? null : tenantFacade.findTenantDetails(tenantId).map(TenantDetails::vatNumber).orElse(null);
        return new Supplier(s.name(), s.registrationNumber(), s.email(), s.phone(), s.address(), number, s.bankName(), s.bankAccountHolder(), s.bankAccountNumber(), s.bankBranchCode(), s.terms());
    }

    Supplier supplier(TenantId tenantId) {
        BookAgencyProfile p = profileRepo.findByTenantId(tenantId.getValue()).orElse(null);
        TenantDetails t = tenantFacade.findTenantDetails(tenantId).orElse(null);
        String fallbackName = t != null && t.companyName() != null ? t.companyName() : "Agency";
        if (p == null) return new Supplier(fallbackName, null, t == null ? null : t.email(), t == null ? null : t.phone(), null, t == null ? null : t.vatNumber(),
                null, null, null, null, null);
        return new Supplier(p.getAgencyName() != null && !p.getAgencyName().isBlank() ? p.getAgencyName() : fallbackName,
                p.getRegistrationNumber(), p.getEmail(), p.getPhone(), p.getPhysicalAddress(), p.getVatNumber(),
                p.getBankName(), p.getBankAccountHolder(), p.getBankAccountNumber(), p.getBankBranchCode(), p.getInvoiceTerms());
    }

    private DocumentBranding branding(TenantId tenantId, Supplier s) {
        String color = tenantFacade.findBrandColor(tenantId).orElse(null);
        String logo = profileRepo.findByTenantId(tenantId.getValue()).map(BookAgencyProfile::getLogoUrl).orElse(null);
        return DocumentBranding.of(s.name(), color, logo, null, false);
    }
}
