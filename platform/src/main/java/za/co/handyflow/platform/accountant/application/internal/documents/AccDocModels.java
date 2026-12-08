package za.co.handyflow.platform.accountant.application.internal.documents;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Plain inputs for the Accountant documents. The service fills them from entities and the tenant's settings; the
 * document classes only format and lay them out, so every document can be built and checked without Spring or a database.
 */
public final class AccDocModels {

    private AccDocModels() {}

    /** A label and an already formatted value. */
    public record Fact(String label, String value) {}

    /** A card on the page: a bold name, plain lines under it, then label/value facts. */
    public record Party(String name, List<String> lines, List<Fact> facts) {}

    /**
     * The practice issuing the document. {@code addressLines} and {@code contactLines} are printed as given;
     * bank fields may be blank, in which case the payment panel asks the client to contact the practice.
     */
    public record Firm(String name, String tagline, String registrationNumber, String vatNumber, String practiceNumber,
                       List<String> addressLines, String phone, String email,
                       String bankName, String bankAccountHolder, String bankAccountNumber, String bankBranchCode, String paymentTerms) {

        public List<String> contactLines() {
            java.util.ArrayList<String> out = new java.util.ArrayList<>();
            if (!AccDocKit.blank(phone)) out.add("Tel " + phone.trim());
            if (!AccDocKit.blank(email)) out.add(email.trim());
            return out;
        }

        public List<String> registrationLines() {
            java.util.ArrayList<String> out = new java.util.ArrayList<>();
            if (!AccDocKit.blank(registrationNumber)) out.add("Reg. no. " + registrationNumber.trim());
            if (!AccDocKit.blank(vatNumber)) out.add("VAT no. " + vatNumber.trim());
            if (!AccDocKit.blank(practiceNumber)) out.add("Practice no. " + practiceNumber.trim());
            return out;
        }

        /** One line for the foot of every page: name and the registration numbers. */
        public String footerLine() {
            StringBuilder b = new StringBuilder(name == null ? "" : name.trim());
            for (String l : registrationLines()) b.append("  ·  ").append(l);
            return b.toString();
        }

        public boolean hasBank() { return !AccDocKit.blank(bankName) && !AccDocKit.blank(bankAccountNumber); }
    }

    /** The client a document is addressed to. {@code legalName} is the registered name, or the trading name when none. */
    public record Client(String legalName, String tradingName, String registrationNumber, String taxReference,
                         String vatNumber, List<String> addressLines, String email) {

        /** "Trading as" only when it differs from the legal name. */
        public String tradingAs() {
            if (AccDocKit.blank(tradingName) || tradingName.trim().equalsIgnoreCase(legalName == null ? "" : legalName.trim())) return null;
            return tradingName.trim();
        }
    }

    /** One charged line. {@code detail} is optional small print under the description (date, practitioner). */
    public record Item(String description, String detail, BigDecimal quantity, String unit, BigDecimal unitPrice,
                       BigDecimal vatRate, BigDecimal amount) {}

    public record Payment(LocalDate date, String method, String reference, BigDecimal amount) {}

    // ── per document ──────────────────────────────────────────────────────────

    /**
     * A fee note, or a tax invoice recorded from one. {@code status} is the fee note status (DRAFT, SENT, PARTIAL, PAID,
     * OVERDUE, WRITTEN_OFF; a recorded tax invoice passes ISSUED). {@code practiceVatRegistered} is the practice's confirmed
     * VAT registration. {@code separateTaxInvoiceNumber} is set when a tax invoice has already been issued for this fee note.
     */
    public record Invoice(String number, String status, LocalDate issueDate, LocalDate dueDate,
                          Client client, List<Item> items, BigDecimal subtotal, BigDecimal vat, BigDecimal total,
                          List<Payment> payments, String notes, boolean practiceVatRegistered, boolean recordedTaxInvoice,
                          String separateTaxInvoiceNumber, LocalDate separateTaxInvoiceDate, LocalDate today) {}

    /** A credit note as recorded (immutable), with the supplier and recipient exactly as they were on the day it was issued. */
    public record CreditNote(String number, LocalDate issueDate, String originalNumber, LocalDate originalDate, String reason,
                             Party supplierAsIssued, Client recipient, List<Item> items, BigDecimal subtotal, BigDecimal vat, BigDecimal total) {}

    /** A statement line: a fee note (debit) or a payment (credit). */
    public record StatementLine(LocalDate date, String reference, String description, BigDecimal debit, BigDecimal credit) {}

    /** An unpaid fee note, for the ageing and the remittance advice. */
    public record OpenItem(String number, LocalDate date, LocalDate due, BigDecimal total, BigDecimal paid) {}

    public record Statement(Client client, String accountNumber, LocalDate statementDate, LocalDate from, LocalDate to,
                            BigDecimal openingBalance, List<StatementLine> lines, List<OpenItem> openItems) {}

    public record GroupMember(String clientName, List<OpenItem> openItems) {}

    public record GroupStatement(String groupName, LocalDate asOf, List<GroupMember> members, boolean someClientsHidden) {}

    public record Receipt(String number, Client client, LocalDate paymentDate, String method, String reference, BigDecimal amount,
                          String feeNoteNumber, LocalDate feeNoteDate, BigDecimal feeNoteTotal, BigDecimal paidBefore,
                          String recordedBy) {}

    /**
     * An engagement letter. {@code text} is the letter's frozen text once sent (or the current preview for a draft); the
     * PDF prints exactly that wording.
     */
    public record Letter(Client client, int version, String title, String status, String text, LocalDate letterDate,
                         String acceptedByName, String acceptedMethod, LocalDate acceptedOn, String declineReason) {}

    public record TbLine(String code, String name, String type, BigDecimal opening, BigDecimal debits, BigDecimal credits, BigDecimal closing) {}

    /** Sign-off state of the financial year the month belongs to. Names and dates may be blank. */
    public record YearState(String yearLabel, String status, String preparedBy, LocalDate preparedOn,
                            String reviewedBy, LocalDate reviewedOn, String signedBy, LocalDate signedOn) {}

    public record TrialBalance(Client client, int year, int month, YearState yearState, List<TbLine> lines,
                               boolean hideZeroLines, LocalDate printedOn) {}
}
