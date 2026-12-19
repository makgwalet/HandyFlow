package za.co.handyflow.platform.property.application.document;

import java.util.List;

/**
 * Plain inputs for the Property documents (templates {@code documents/property-*.html}). Every value is already
 * formatted for print (money via {@link PropertyDocFormat#money}, dates via {@link PropertyDocFormat#date}); the
 * templates only lay them out. Thymeleaf escapes every value, so tenant text cannot inject markup.
 *
 * <p>Tones are fixed status colours, never the brand colour: {@code ok}, {@code warn}, {@code bad}, {@code info},
 * {@code neutral}, or null/empty for none.
 */
public final class PropertyDocModels {

    private PropertyDocModels() {}

    // ── Shared parts ────────────────────────────────────────────────────────

    /** Document head: letterhead right-hand side, fact strip and running footer. */
    public record Head(String kind, String title, String number, String subtitle, List<Fact> facts,
                       String footerLine, String issuedLine, String fingerprint, String watermark, boolean poweredBy) {
        public Head {
            facts = facts == null ? List.of() : List.copyOf(facts);
        }
        public boolean hasWatermark() { return watermark != null && !watermark.isBlank(); }
    }

    /** One cell of the fact strip under the letterhead. */
    public record Fact(String label, String value, String tone) {
        public static Fact of(String label, String value) { return new Fact(label, value, null); }
    }

    /** Landlord (or agency) letterhead: trading name, legal name, two short lines of address, contact and registration. */
    public record Company(String name, String legalName, List<String> lines) {
        public Company { lines = lines == null ? List.of() : List.copyOf(lines); }
    }

    /** An addressee or party block. */
    public record Party(String heading, String name, List<String> lines) {
        public Party { lines = lines == null ? List.of() : List.copyOf(lines); }
    }

    public record Line(String label, String value) {}

    /** A fact with an optional note underneath and an optional tone (key dates, timelines, year to date). */
    public record KeyFact(String label, String value, String note, String tone) {
        public static KeyFact of(String label, String value, String note) { return new KeyFact(label, value, note, null); }
    }

    public record Tile(String label, String value, String note, String tone) {}

    /** Callout box. kind: info, warn or bad. */
    public record Note(String kind, String title, String text) {}

    /** Signature block. signedLine is the electronic signing evidence, or null for a wet-ink line. */
    public record Signature(String role, String name, String signedLine) {}

    public record PayDetails(String bank, String accountName, String accountNumber, String branchCode,
                             String reference, String note) {}

    /** A row of a summary box (label, amount, tone); the first row gets extra top padding. */
    public record Step(String label, String value, String tone, boolean first) {}

    // ── D-01 Tenant statement ───────────────────────────────────────────────

    public record StatementDoc(Head head, Party tenant, String opening, String charges, String payments,
                               String dueLabel, String dueNote, String dueAmount, String depositLine,
                               List<Note> messages, List<TxRow> rows, List<AgeBucket> ageing, PayDetails pay,
                               String contactLine, Slip slip) {
        public StatementDoc {
            messages = messages == null ? List.of() : List.copyOf(messages);
            rows = List.copyOf(rows);
            ageing = List.copyOf(ageing);
        }
    }

    /** kind: OPENING, CHARGE, RECEIPT, CREDIT, REVERSAL. Empty strings for blank money cells. */
    public record TxRow(String date, String reference, String description, String detail,
                        String charge, String payment, String balance, String kind) {}

    public record AgeBucket(String label, String amount, boolean hot) {}

    public record Slip(String tenant, String unit, String reference, String dueDate, String amountDue) {}

    // ── D-02 Receipt ────────────────────────────────────────────────────────

    public record ReceiptDoc(Head head, Party tenant, String heroLabel, String heroNote, String amount,
                             List<Note> messages, List<Line> payment, List<Line> lease, List<Allocation> allocations,
                             List<Tile> tiles, String legalLine, List<Signature> signatures) {
        public ReceiptDoc {
            messages = messages == null ? List.of() : List.copyOf(messages);
        }
    }

    public record Allocation(String reference, String description, String due, String amount, String paid, String owing) {}

    // ── D-06 Tax invoice / credit note ──────────────────────────────────────

    public record TaxInvoiceDoc(Head head, Party supplier, Party recipient, List<InvoiceLine> lines, List<Line> vatSummary,
                                String totalExcl, String vatLabel, String totalVat, String totalLabel, String totalIncl,
                                List<Note> messages, PayDetails pay, String legalLine) {
        public TaxInvoiceDoc {
            messages = messages == null ? List.of() : List.copyOf(messages);
        }
    }

    public record InvoiceLine(String no, String description, String detail, String period, String excl, String vat, String incl) {}

    // ── D-03 Inspection report ──────────────────────────────────────────────

    public record InspectionDoc(Head head, List<Tile> tiles, List<Line> attendance, List<Line> metersAndKeys,
                                boolean compare, String attentionTitle, List<Finding> attention, String totalCost,
                                List<Room> rooms, String conditionKey, String photoTitle, List<List<Photo>> photoRows,
                                String declaration, List<Signature> signatures, String legalLine) {}

    public record Finding(String room, String item, String before, String beforeTone, String now, String nowTone,
                          String notes, String photos, String cost) {}

    public record Room(String name, List<RoomItem> items) {}

    public record RoomItem(String item, String before, String beforeTone, String now, String nowTone, String notes, String photos) {}

    /** dataUri: a stored photo read by the service and checked like DocumentBranding.safeLogo (JPEG/PNG only). */
    public record Photo(String ref, String caption, String dataUri) {}

    // ── D-05 Deposit statement ──────────────────────────────────────────────

    public record DepositDoc(Head head, Party tenant, List<Step> waterfall, String resultLabel, String resultNote,
                             String resultAmount, List<Note> messages, boolean settlement, List<Deduction> deductions,
                             String totalDeductions, List<KeyFact> timeline, String interestTitle,
                             List<InterestRow> interest, String legalLine, List<Signature> signatures) {
        public DepositDoc {
            messages = messages == null ? List.of() : List.copyOf(messages);
            deductions = deductions == null ? List.of() : List.copyOf(deductions);
            timeline = timeline == null ? List.of() : List.copyOf(timeline);
            signatures = signatures == null ? List.of() : List.copyOf(signatures);
        }
    }

    public record Deduction(String no, String item, String reason, String evidence, String amount) {}

    public record InterestRow(String month, String rate, String interest, String balance) {}

    // ── D-07 Notices ────────────────────────────────────────────────────────

    public record NoticeDoc(Head head, Party to, List<Line> refs, String subject, String salutation, List<String> intro,
                            List<KeyFact> keyDates, List<Option> options, List<String> body, String closing,
                            List<Signature> signatures, String attachmentNote, String legalLine) {
        public NoticeDoc {
            keyDates = keyDates == null ? List.of() : List.copyOf(keyDates);
            options = options == null ? List.of() : List.copyOf(options);
        }
    }

    public record Option(String no, String title, String text) {}

    // ── D-04 Lease schedule ─────────────────────────────────────────────────

    /** parties: Party entries; insert {@code new Party("gap", "", List.of())} between cards. */
    public record LeaseScheduleDoc(Head head, List<Party> parties, List<ScheduleGroup> groups, List<Note> messages,
                                   String declaration, List<Signature> signatures, boolean paper, String legalLine) {
        public LeaseScheduleDoc {
            messages = messages == null ? List.of() : List.copyOf(messages);
        }
    }

    public record ScheduleGroup(String title, List<ScheduleRow> rows) {}

    public record ScheduleRow(String no, String label, String value, String note) {}

    // ── D-08 Owner statement ────────────────────────────────────────────────

    public record OwnerStatementDoc(Head head, Party owner, List<Step> waterfall, String payoutLabel, String payoutNote,
                                    String payoutAmount, List<OwnerUnit> units, String totalCharged, String totalCollected,
                                    String totalArrears, List<OwnerDeduction> deductions, String totalDeductions,
                                    List<KeyFact> ytd, String legalLine) {}

    public record OwnerUnit(String unit, String tenant, String charged, String collected, String arrears, String status, String tone) {}

    public record OwnerDeduction(String date, String description, String supplier, String excl, String vat, String amount) {}

    // ── D-09..D-12 Reports ──────────────────────────────────────────────────

    public record ReportDoc(Head head, List<Tile> tiles, List<Column> columns, List<ReportGroup> groups,
                            List<Cell> total, String footnote) {}

    /** css: "" or "num"; style: e.g. "width:8%". */
    public record Column(String label, String css, String style) {}

    /** subtotal may be null. */
    public record ReportGroup(String title, List<List<Cell>> rows, List<Cell> subtotal) {}

    /** css: any of num, b, wrap, faint, ink-ok, ink-warn, ink-bad (space separated). */
    public record Cell(String text, String css) {
        public static Cell of(String text) { return new Cell(text, ""); }
        public static Cell num(String text) { return new Cell(text, "num"); }
    }
}
