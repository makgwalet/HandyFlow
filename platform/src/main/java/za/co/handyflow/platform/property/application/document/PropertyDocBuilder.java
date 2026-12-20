package za.co.handyflow.platform.property.application.document;

import za.co.handyflow.platform.property.application.document.PropertyDocModels.*;
import za.co.handyflow.platform.property.domain.model.InspectionRules;
import za.co.handyflow.platform.property.domain.model.RentEngine;
import za.co.handyflow.platform.property.dto.DepositDtos;
import za.co.handyflow.platform.property.dto.LedgerDtos.ArrearsRow;
import za.co.handyflow.platform.property.dto.LedgerDtos.TxRow;

import java.math.BigDecimal;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Turns ledger, deposit and notice facts into the print models. No database and no framework, so the sums on a statement can be tested
 * on their own. Everything returned is already formatted for print (see {@link PropertyDocFormat}).
 */
public final class PropertyDocBuilder {

    private PropertyDocBuilder() {}

    /** The landlord as printed on a letterhead. bank may be null when none is set. */
    public record Landlord(String name, String legalName, List<String> lines, String vatNumber, String bankName, String accountName,
                           String accountNumber, String branchCode, String contactLine) {
        public Company company() {
            List<String> l = new ArrayList<>(lines == null ? List.of() : lines);
            if (vatNumber != null && !vatNumber.isBlank()) l.add("VAT registration no. " + vatNumber);
            return new Company(name, legalName, l);
        }
        public boolean hasBank() { return accountNumber != null && !accountNumber.isBlank(); }
        public PayDetails pay(String reference, String note) {
            return hasBank() ? new PayDetails(bankName, accountName != null ? accountName : name, accountNumber, branchCode, reference, note) : null;
        }
    }

    /** The tenant and the unit as printed. */
    public record Lessee(String name, String unitLabel, String leaseRef, List<String> addressLines) {
        public Party party(String heading) { return new Party(heading, name, addressLines); }
    }

    public static String shortRef(UUID id) { return id.toString().replace("-", "").substring(0, 6).toUpperCase(); }

    /** First 32 hex characters of SHA-256 of the printed content, grouped for the footer; lets a reader see if a copy was altered. */
    public static String fingerprintOf(String content) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return PropertyDocFormat.fingerprint(HexFormat.of().formatHex(d));
        } catch (java.security.NoSuchAlgorithmException e) {
            return null;
        }
    }

    private static Head head(Landlord l, String kind, String title, String number, String subtitle, List<Fact> facts, Instant now, String fingerprint) {
        return new Head(kind, title, number, subtitle, facts, l.legalName() != null ? l.legalName() + " · " + number : l.name() + " · " + number,
                PropertyDocFormat.issued(now), fingerprint, null, false);
    }

    // ── D-01 Statement ──────────────────────────────────────────────────────

    /**
     * A statement for one lease between two dates. Rows are the ledger rows (oldest first). Reversed rows and their reversals are shown,
     * because a statement that hides them cannot be agreed to the ledger. Ageing counts open charges only.
     */
    public static StatementDoc statement(Landlord l, Lessee t, List<TxRow> ledger, LocalDate from, LocalDate to, int graceDays, LocalDate today,
                                         BigDecimal depositHeld, BigDecimal credit, Instant now) {
        BigDecimal opening = BigDecimal.ZERO;
        BigDecimal charges = BigDecimal.ZERO;
        BigDecimal payments = BigDecimal.ZERO;
        List<TxRow> rows = new ArrayList<>();
        BigDecimal close = BigDecimal.ZERO;
        for (TxRow r : ledger) {
            if (r.date().isAfter(to)) continue;
            close = r.runningBalance();
            if (r.date().isBefore(from)) { opening = r.runningBalance(); continue; }
            rows.add(r);
            if (increases(r, ledger)) charges = charges.add(r.amount()); else payments = payments.add(r.amount());
        }
        List<TxRow> out = new ArrayList<>();
        List<PropertyDocModels.TxRow> printed = new ArrayList<>();
        printed.add(new PropertyDocModels.TxRow(PropertyDocFormat.date(from), "", "Balance brought forward", null, "", "", PropertyDocFormat.money(opening), "OPENING"));
        for (TxRow r : rows) {
            boolean up = increases(r, ledger);
            String kind = "REVERSAL".equals(r.type()) ? "REVERSAL" : r.type();
            String desc = r.description() != null ? r.description() : label(r);
            String detail = r.reversed() ? "Reversed" : "REVERSAL".equals(r.type()) && r.reason() != null ? r.reason() : "CREDIT".equals(r.type()) ? r.reason() : null;
            printed.add(new PropertyDocModels.TxRow(PropertyDocFormat.date(r.date()), refOf(r), desc, detail,
                    up ? PropertyDocFormat.money(r.amount()) : "", up ? "" : PropertyDocFormat.credit(r.amount()), PropertyDocFormat.money(r.runningBalance()), kind));
        }

        // ageing of open charges as at today
        Map<String, BigDecimal> bucket = new LinkedHashMap<>();
        for (String b : List.of("CURRENT", "D1_30", "D31_60", "D61_90", "D90_PLUS")) bucket.put(b, BigDecimal.ZERO);
        BigDecimal overdue = BigDecimal.ZERO;
        LocalDate nextDue = null;
        BigDecimal open = BigDecimal.ZERO;
        for (TxRow r : ledger) {
            if (!"CHARGE".equals(r.type()) || r.reversed() || r.owing() == null || r.owing().signum() <= 0 || r.dueDate() == null) continue;
            bucket.merge(RentEngine.bucket(r.dueDate(), today), r.owing(), BigDecimal::add);
            open = open.add(r.owing());
            if (RentEngine.overdue(r.dueDate(), graceDays, today)) overdue = overdue.add(r.owing());
            else if (nextDue == null || r.dueDate().isBefore(nextDue)) nextDue = r.dueDate();
        }
        BigDecimal due = RentEngine.money(open.subtract(credit == null ? BigDecimal.ZERO : credit));
        List<AgeBucket> ageing = List.of(
                new AgeBucket("Not yet due", PropertyDocFormat.money(bucket.get("CURRENT")), false),
                new AgeBucket("1–30 days late", PropertyDocFormat.money(bucket.get("D1_30")), bucket.get("D1_30").signum() > 0),
                new AgeBucket("31–60 days late", PropertyDocFormat.money(bucket.get("D31_60")), bucket.get("D31_60").signum() > 0),
                new AgeBucket("61–90 days late", PropertyDocFormat.money(bucket.get("D61_90")), bucket.get("D61_90").signum() > 0),
                new AgeBucket("Over 90 days late", PropertyDocFormat.money(bucket.get("D90_PLUS")), bucket.get("D90_PLUS").signum() > 0));

        List<Note> messages = new ArrayList<>();
        if (overdue.signum() > 0) messages.add(new Note("warn", PropertyDocFormat.money(overdue) + " is overdue",
                "Please pay the overdue amount now. If you have already paid, send us your proof of payment."));
        if (credit != null && credit.signum() > 0) messages.add(new Note("info", PropertyDocFormat.money(credit) + " credit on your account",
                "You paid more than you owed. We will use it on your next charge."));

        String ref = t.leaseRef();
        String number = "ST-" + to.getYear() + String.format("%02d", to.getMonthValue()) + "-" + ref;
        String dueLabel = due.signum() <= 0 ? "Nothing due" : nextDue != null && overdue.signum() == 0 ? "Amount due by " + PropertyDocFormat.date(nextDue) : "Amount due now";
        String dueNote = overdue.signum() > 0 ? "Includes " + PropertyDocFormat.money(overdue) + " overdue" : due.signum() < 0 ? "You are in credit" : "";
        String content = number + opening + charges + payments + due + printed;
        Head h = head(l, "Statement", t.unitLabel(), number, null, List.of(Fact.of("From", PropertyDocFormat.date(from)), Fact.of("To", PropertyDocFormat.date(to)),
                overdue.signum() > 0 ? new Fact("Past due", PropertyDocFormat.money(overdue), "bad") : Fact.of("Past due", PropertyDocFormat.money(BigDecimal.ZERO))), now, fingerprintOf(content));
        return new StatementDoc(h, t.party("Statement for"), PropertyDocFormat.money(opening), PropertyDocFormat.money(charges), PropertyDocFormat.credit(payments),
                dueLabel, dueNote, PropertyDocFormat.money(due.max(BigDecimal.ZERO)),
                depositHeld != null && depositHeld.signum() > 0 ? "Deposit held for you: " + PropertyDocFormat.money(depositHeld) : null,
                messages, printed, ageing, l.pay(t.leaseRef(), "Use this reference so your payment reaches the right account."),
                l.contactLine(), new Slip(t.name(), t.unitLabel(), t.leaseRef(), PropertyDocFormat.date(nextDue), PropertyDocFormat.money(due.max(BigDecimal.ZERO))));
    }

    private static boolean increases(TxRow r, List<TxRow> all) {
        if ("CHARGE".equals(r.type())) return true;
        if (!"REVERSAL".equals(r.type())) return false;
        // a reversal moves the balance the opposite way to what it reverses; the ledger already worked the running balance out
        int i = all.indexOf(r);
        if (i <= 0) return false;
        BigDecimal before = all.get(i - 1).runningBalance();
        return r.runningBalance().compareTo(before) > 0;
    }

    private static String label(TxRow r) {
        return switch (r.type()) {
            case "CHARGE" -> r.chargeType() == null ? "Charge" : r.chargeType().substring(0, 1) + r.chargeType().substring(1).toLowerCase().replace('_', ' ');
            case "RECEIPT" -> "Payment received";
            case "CREDIT" -> "Credit";
            default -> "Reversal";
        };
    }

    private static String refOf(TxRow r) {
        if (r.invoiceNumber() != null) return r.invoiceNumber();
        if (r.reference() != null) return r.reference();
        return "";
    }

    // ── D-02 Receipt ────────────────────────────────────────────────────────

    public record Alloc(String reference, String description, LocalDate due, BigDecimal charge, BigDecimal paidNow, BigDecimal owing) {}

    public static ReceiptDoc receipt(Landlord l, Lessee t, UUID receiptId, LocalDate date, BigDecimal amount, String method, String reference,
                                     List<Alloc> allocations, BigDecimal unallocated, BigDecimal balanceNow, Instant now) {
        String number = "RC-" + date.getYear() + "-" + shortRef(receiptId);
        List<Allocation> al = new ArrayList<>();
        for (Alloc a : allocations)
            al.add(new Allocation(a.reference() == null ? "" : a.reference(), a.description(), PropertyDocFormat.date(a.due()), PropertyDocFormat.money(a.charge()),
                    PropertyDocFormat.money(a.paidNow()), PropertyDocFormat.money(a.owing())));
        List<Line> pay = new ArrayList<>(List.of(new Line("Date", PropertyDocFormat.date(date)), new Line("Method", method == null ? "—" : method)));
        if (reference != null && !reference.isBlank()) pay.add(new Line("Reference", reference));
        List<Line> lease = List.of(new Line("Unit", t.unitLabel()), new Line("Lease", t.leaseRef()));
        List<Note> msgs = new ArrayList<>();
        if (unallocated != null && unallocated.signum() > 0)
            msgs.add(new Note("info", PropertyDocFormat.money(unallocated) + " held as credit", "This part was more than you owed. It will be used on your next charge."));
        BigDecimal bal = balanceNow == null ? BigDecimal.ZERO : balanceNow;
        List<Tile> tiles = List.of(new Tile("Balance now", PropertyDocFormat.money(bal), bal.signum() > 0 ? "Still owing" : bal.signum() < 0 ? "In credit" : "Paid up", bal.signum() > 0 ? "warn" : "ok"));
        Head h = head(l, "Receipt", "Payment received", number, null, List.of(Fact.of("Date", PropertyDocFormat.date(date)), Fact.of("Amount", PropertyDocFormat.money(amount))), now,
                fingerprintOf(number + amount + date + al));
        return new ReceiptDoc(h, t.party("Received from"), "Received with thanks", (method == null ? "Payment" : method) + " · " + PropertyDocFormat.date(date),
                PropertyDocFormat.money(amount), msgs, pay, lease, al, tiles, "This receipt confirms the payment above. Keep it for your records.", List.of());
    }

    // ── D-06 Tax invoice ────────────────────────────────────────────────────

    /**
     * An invoice for one charge. A VAT-exempt landlord prints an invoice, not a tax invoice, and no VAT lines. The supplier must carry a VAT
     * number for a tax invoice (VAT Act s20); without one the document says "Invoice".
     */
    public static TaxInvoiceDoc invoice(Landlord l, Lessee t, String recipientVat, TxRow charge, String period, String unitDetail, Instant now) {
        boolean vat = charge.vat() != null && charge.vat().signum() > 0;
        boolean taxInvoice = vat && l.vatNumber() != null && !l.vatNumber().isBlank();
        String number = charge.invoiceNumber() != null ? charge.invoiceNumber() : "INV-" + shortRef(charge.id());
        List<Party> noop = List.of();
        List<String> recipient = new ArrayList<>(t.addressLines() == null ? List.of() : t.addressLines());
        if (recipientVat != null && !recipientVat.isBlank()) recipient.add("VAT registration no. " + recipientVat);
        List<InvoiceLine> lines = List.of(new InvoiceLine("1", charge.description() == null ? label(charge) : charge.description(), unitDetail, period,
                PropertyDocFormat.money(charge.excl()), PropertyDocFormat.money(charge.vat() == null ? BigDecimal.ZERO : charge.vat()), PropertyDocFormat.money(charge.amount())));
        List<Line> summary = vat ? List.of(new Line("Standard rate supplies", PropertyDocFormat.money(charge.excl())))
                : List.of(new Line("Exempt supplies (residential rent)", PropertyDocFormat.money(charge.excl())));
        String kind = taxInvoice ? "Tax invoice" : "Invoice";
        Head h = head(l, kind, t.unitLabel(), number, null, List.of(Fact.of("Date", PropertyDocFormat.date(charge.date())), Fact.of("Due", PropertyDocFormat.date(charge.dueDate()))), now,
                fingerprintOf(number + charge.amount() + charge.date()));
        return new TaxInvoiceDoc(h, new Party("Supplier", l.legalName() != null ? l.legalName() : l.name(), l.company().lines()),
                new Party("To", t.name(), recipient), lines, summary, PropertyDocFormat.money(charge.excl()), vat ? "VAT" : "VAT (exempt)",
                PropertyDocFormat.money(charge.vat() == null ? BigDecimal.ZERO : charge.vat()), "Total due by " + PropertyDocFormat.date(charge.dueDate()),
                PropertyDocFormat.money(charge.amount()), List.of(), l.pay(number, "Use the invoice number as your payment reference."),
                taxInvoice ? "This is a tax invoice in terms of section 20 of the Value-Added Tax Act." : "No VAT is charged on this supply.");
    }

    // ── D-05 Deposit statement ──────────────────────────────────────────────

    public static DepositDoc deposit(Landlord l, Lessee t, DepositDtos.DepositStatement s, Instant now) {
        boolean settled = s.settlement() != null;
        BigDecimal held = settled ? s.settlement().held() : s.held();
        BigDecimal interest = s.interest();
        BigDecimal ded = settled ? s.settlement().applied() : s.deductions();
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("Deposit received", PropertyDocFormat.money(held), null, true));
        steps.add(new Step("Interest earned for you", PropertyDocFormat.money(interest), "ok", false));
        steps.add(new Step("Less deductions", PropertyDocFormat.money(ded.negate()), ded.signum() > 0 ? "bad" : null, false));
        BigDecimal result = settled ? s.settlement().refunded() : s.refundIfSettledToday();
        BigDecimal shortfall = settled ? s.settlement().shortfall() : BigDecimal.ZERO;
        List<Deduction> dl = new ArrayList<>();
        int n = 1;
        for (var d : s.deductionItems()) dl.add(new Deduction(String.valueOf(n++), d.item(), d.reason(), d.evidence(), PropertyDocFormat.money(d.amount())));
        List<KeyFact> timeline = new ArrayList<>();
        timeline.add(KeyFact.of("Lease ends", PropertyDocFormat.date(s.leaseEnd()), null));
        if (s.refundDeadline() != null) timeline.add(new KeyFact(settled ? "Refund was due" : "Refund due by", PropertyDocFormat.date(s.refundDeadline()), null, s.refundOverdue() ? "bad" : null));
        List<Note> msgs = new ArrayList<>();
        if (shortfall.signum() > 0) msgs.add(new Note("warn", PropertyDocFormat.money(shortfall) + " is still owing",
                "The costs were more than the deposit. The difference is on your account."));
        if (!settled) msgs.add(new Note("info", "This is where your deposit stands today", "The final figure is set when the lease has ended and the deposit is settled."));
        List<InterestRow> ir = new ArrayList<>();
        for (var m : s.interestMonths()) ir.add(new InterestRow(m.month(), m.ratePercent() == null ? "—" : PropertyDocFormat.percent(m.ratePercent()), PropertyDocFormat.money(m.interest()), PropertyDocFormat.money(m.closing())));
        String number = "DS-" + (settled ? s.settlement().settledOn().getYear() : LocalDate.now().getYear()) + "-" + t.leaseRef();
        Head h = head(l, settled ? "Deposit refund statement" : "Deposit statement", t.unitLabel(), number, null, List.of(Fact.of("Held", PropertyDocFormat.money(held)),
                Fact.of("Interest", PropertyDocFormat.money(interest))), now, fingerprintOf(number + held + interest + ded + result));
        return new DepositDoc(h, t.party("Statement for"), steps, settled ? "Refunded to you" : "Refund if settled today",
                settled ? "Refunded on " + PropertyDocFormat.date(s.settlement().settledOn()) : "Based on the deductions listed so far", PropertyDocFormat.money(result), msgs, settled,
                dl, PropertyDocFormat.money(ded), timeline, "Interest on your deposit", ir,
                "The landlord holds the deposit for the tenant and pays interest on it (Rental Housing Act section 5).", List.of());
    }

    // ── D-03 Inspection report ──────────────────────────────────────────────

    public record InspectionPhotoIn(int number, String room, String caption, String dataUri) {}
    public record InspectionReportInput(String number, String type, LocalDate date, String unitLabel, String tenantName, boolean signed,
                                        Boolean tenantPresent, String tenantRep, String inspectedBy, String electricity, String water, Integer keysHanded,
                                        String moveInNumber, List<InspectionRules.Compared> items, Map<String, List<Integer>> photosByItem,
                                        List<InspectionPhotoIn> photos, String tenantSignedName, String agentSignedName, Instant signedAt) {}

    private static String typeLabel(String t) {
        return switch (t == null ? "" : t) { case "MOVE_IN" -> "Move-in"; case "MOVE_OUT" -> "Move-out"; case "ROUTINE" -> "Routine"; case "MAINTENANCE" -> "Maintenance"; default -> t; };
    }

    private static String photoText(Map<String, List<Integer>> by, String room, String item) {
        List<Integer> l = by.get(InspectionRules.itemKey(room, item));
        return l == null || l.isEmpty() ? "" : String.join(", ", l.stream().map(InspectionRules::photoRef).toList());
    }

    public static InspectionDoc inspection(Landlord l, InspectionReportInput in, Instant now) {
        boolean compare = "MOVE_OUT".equals(in.type()) && in.moveInNumber() != null;
        var rows = in.items();
        var attention = InspectionRules.attention(rows, compare);
        BigDecimal cost = InspectionRules.totalCost(rows, compare);
        String num = in.number() == null ? "DRAFT" : in.number();
        String title = typeLabel(in.type()) + " inspection";
        List<Tile> tiles = List.of(
                new Tile("Items checked", String.valueOf(rows.stream().filter(r -> r.now().condition() != InspectionRules.Condition.NA).count()), rows.size() + " lines", null),
                new Tile("Need attention", String.valueOf(attention.size()), compare ? "worse than at move-in" : "poor or damaged", attention.isEmpty() ? "ok" : "bad"),
                new Tile("Estimated cost", PropertyDocFormat.money(cost), "to restore", cost.signum() > 0 ? "warn" : null),
                new Tile("Photos", String.valueOf(in.photos().size()), "attached", null));
        List<Line> attendance = List.of(new Line("Inspected on", PropertyDocFormat.date(in.date())), new Line("Inspected by", in.inspectedBy() == null ? "—" : in.inspectedBy()),
                new Line("Tenant", in.tenantName() == null ? "—" : in.tenantName()),
                new Line("Tenant present", in.tenantPresent() == null ? "—" : in.tenantPresent() ? "Yes" + (in.tenantRep() == null || in.tenantRep().isBlank() ? "" : " (" + in.tenantRep() + ")") : "No"));
        List<Line> meters = List.of(new Line("Electricity", in.electricity() == null || in.electricity().isBlank() ? "—" : in.electricity()),
                new Line("Water", in.water() == null || in.water().isBlank() ? "—" : in.water()), new Line("Keys handed over", in.keysHanded() == null ? "—" : String.valueOf(in.keysHanded())));
        List<Finding> findings = new ArrayList<>();
        for (var c : attention) {
            var it = c.now();
            findings.add(new Finding(it.room(), it.item(), c.before() == null ? "—" : c.before().label, c.before() == null ? "neutral" : c.before().tone, it.condition().label, it.condition().tone,
                    it.notes() == null || it.notes().isBlank() ? "—" : it.notes(), photoText(in.photosByItem(), it.room(), it.item()), it.estCost() == null ? "—" : PropertyDocFormat.money(it.estCost())));
        }
        Map<String, List<RoomItem>> byRoom = new LinkedHashMap<>();
        for (var c : rows) {
            var it = c.now();
            byRoom.computeIfAbsent(it.room(), k -> new ArrayList<>()).add(new RoomItem(it.item(), c.before() == null ? "—" : c.before().label, c.before() == null ? "neutral" : c.before().tone,
                    it.condition().label, it.condition().tone, it.notes() == null || it.notes().isBlank() ? "—" : it.notes(), photoText(in.photosByItem(), it.room(), it.item())));
        }
        List<Room> rooms = new ArrayList<>(); byRoom.forEach((k, v) -> rooms.add(new Room(k, v)));
        List<Photo> photos = new ArrayList<>();
        for (var p : in.photos()) photos.add(new Photo(InspectionRules.photoRef(p.number()), (p.room() == null || p.room().isBlank() ? "" : p.room() + (p.caption() == null || p.caption().isBlank() ? "" : " · ")) + (p.caption() == null ? "" : p.caption()), p.dataUri()));
        String declaration = Boolean.FALSE.equals(in.tenantPresent())
                ? "This report records the condition of the unit when it was inspected on " + PropertyDocFormat.longDate(in.date()) + ". The tenant did not attend. A copy is to be given to the tenant."
                : "This report records the condition of the unit when it was inspected on " + PropertyDocFormat.longDate(in.date()) + ". The tenant was given the chance to attend and to add comments.";
        String agentLine = in.signed() && in.signedAt() != null ? "Signed on screen · " + PropertyDocFormat.issued(in.signedAt()).replace("Issued ", "") : null;
        List<Signature> sigs = List.of(
                new Signature("Landlord or agent", in.agentSignedName() == null ? "" : in.agentSignedName(), agentLine),
                new Signature("Tenant", in.tenantSignedName() == null ? (in.tenantName() == null ? "" : in.tenantName()) : in.tenantSignedName(),
                        in.signed() && Boolean.TRUE.equals(in.tenantPresent()) && in.signedAt() != null ? "Agreed in person · " + PropertyDocFormat.issued(in.signedAt()).replace("Issued ", "") : null));
        Head h = head(l, title, in.unitLabel(), num, null, List.of(Fact.of("Unit", in.unitLabel()), Fact.of("Date", PropertyDocFormat.date(in.date()))), now,
                fingerprintOf(num + in.date() + rows.size() + cost + in.photos().size()));
        h = in.signed() ? h : new Head(h.kind(), h.title(), h.number(), h.subtitle(), h.facts(), h.footerLine(), h.issuedLine(), h.fingerprint(), "DRAFT", h.poweredBy());
        return new InspectionDoc(h, tiles, attendance, meters, compare, compare ? "What changed since move-in" : "What needs attention", findings, PropertyDocFormat.money(cost), rooms,
                "Good · Fair · Poor · Damaged · N/A (not there or not applicable)", "Photos", InspectionRules.rows(photos, 4), declaration, sigs,
                "Rental Housing Act 50 of 1999: the landlord and tenant inspect the unit at the start and at the end of the lease.");
    }

    // ── D-08 Owner statement ────────────────────────────────────────────────

    public record OwnerUnitLine(String unit, String tenant, BigDecimal charged, BigDecimal collected, BigDecimal arrears) {}
    public record OwnerDeductionLine(LocalDate date, String description, String supplier, BigDecimal excl, BigDecimal vat) {}
    public record OwnerStatementInput(String number, String ownerName, List<String> ownerLines, int year, int month,
                                      BigDecimal collected, BigDecimal commissionExcl, BigDecimal commissionVat, BigDecimal expenses,
                                      BigDecimal broughtForward, BigDecimal reserve, BigDecimal payout, BigDecimal carriedForward,
                                      boolean paid, LocalDate paidOn, String paidReference,
                                      List<OwnerUnitLine> units, List<OwnerDeductionLine> deductions,
                                      BigDecimal ytdCollected, BigDecimal ytdCommission, BigDecimal ytdPaid) {}

    public static OwnerStatementDoc ownerStatement(Landlord l, OwnerStatementInput in, Instant now) {
        LocalDate first = LocalDate.of(in.year(), in.month(), 1);
        String period = PropertyDocFormat.month(first);
        List<Step> steps = new ArrayList<>();
        steps.add(new Step("Rent and charges collected", PropertyDocFormat.money(in.collected()), null, true));
        steps.add(new Step("Less our commission", PropertyDocFormat.money(in.commissionExcl().negate()), in.commissionExcl().signum() > 0 ? "bad" : null, false));
        if (in.commissionVat().signum() > 0) steps.add(new Step("Less VAT on commission", PropertyDocFormat.money(in.commissionVat().negate()), "bad", false));
        steps.add(new Step("Less costs paid for you", PropertyDocFormat.money(in.expenses().negate()), in.expenses().signum() > 0 ? "bad" : null, false));
        if (in.broughtForward().signum() != 0) steps.add(new Step("Brought forward from last month", PropertyDocFormat.money(in.broughtForward()), "bad", false));
        if (in.reserve().signum() > 0) steps.add(new Step("Held back as a reserve", PropertyDocFormat.money(in.reserve().negate()), null, false));
        String label, note;
        if (in.carriedForward().signum() < 0) { label = "Nothing to pay this month"; note = PropertyDocFormat.money(in.carriedForward().abs()) + " is carried to next month"; }
        else if (in.paid()) { label = "Paid to you"; note = "EFT on " + PropertyDocFormat.date(in.paidOn()) + (in.paidReference() == null || in.paidReference().isBlank() ? "" : ", ref " + in.paidReference()); }
        else { label = "To be paid to you"; note = "We will pay this into your bank account"; }
        BigDecimal ch = BigDecimal.ZERO, co = BigDecimal.ZERO, ar = BigDecimal.ZERO;
        List<OwnerUnit> units = new ArrayList<>();
        for (OwnerUnitLine u : in.units()) {
            ch = ch.add(u.charged()); co = co.add(u.collected()); ar = ar.add(u.arrears());
            boolean owing = u.arrears().signum() > 0;
            units.add(new OwnerUnit(u.unit(), u.tenant(), PropertyDocFormat.money(u.charged()), PropertyDocFormat.money(u.collected()), PropertyDocFormat.money(u.arrears()),
                    owing ? "In arrears" : "Paid", owing ? "bad" : "ok"));
        }
        List<OwnerDeduction> ded = new ArrayList<>();
        LocalDate end = first.withDayOfMonth(first.lengthOfMonth());
        BigDecimal tot = BigDecimal.ZERO;
        if (in.commissionExcl().signum() > 0) {
            ded.add(new OwnerDeduction(PropertyDocFormat.date(end), "Management commission", "—", PropertyDocFormat.money(in.commissionExcl()), PropertyDocFormat.money(in.commissionVat()),
                    PropertyDocFormat.money(in.commissionExcl().add(in.commissionVat()))));
            tot = tot.add(in.commissionExcl()).add(in.commissionVat());
        }
        for (OwnerDeductionLine d : in.deductions()) {
            ded.add(new OwnerDeduction(PropertyDocFormat.date(d.date()), d.description(), d.supplier() == null || d.supplier().isBlank() ? "—" : d.supplier(),
                    PropertyDocFormat.money(d.excl()), PropertyDocFormat.money(d.vat()), PropertyDocFormat.money(d.excl().add(d.vat()))));
            tot = tot.add(d.excl()).add(d.vat());
        }
        List<KeyFact> ytd = List.of(KeyFact.of("Collected", PropertyDocFormat.money(in.ytdCollected()), null), KeyFact.of("Commission", PropertyDocFormat.money(in.ytdCommission()), null),
                KeyFact.of("Paid to you", PropertyDocFormat.money(in.ytdPaid()), null));
        Head h = head(l, "Owner statement", period, in.number(), null, List.of(Fact.of("Period", period), Fact.of("Collected", PropertyDocFormat.money(in.collected()))), now,
                fingerprintOf(in.number() + in.collected() + in.payout() + in.expenses()));
        return new OwnerStatementDoc(h, new Party("Owner", in.ownerName(), in.ownerLines()), steps, label, note, PropertyDocFormat.money(in.payout()), units,
                PropertyDocFormat.money(ch), PropertyDocFormat.money(co), PropertyDocFormat.money(ar), ded, PropertyDocFormat.money(tot), ytd,
                "This statement shows money collected and held in trust for you. Tenant deposits are not part of it.");
    }

    // ── D-07 Notices ────────────────────────────────────────────────────────

    public static NoticeDoc expiryNotice(Landlord l, Lessee t, DepositDtos.NoticeResponse n, LocalDate termEnd, BigDecimal currentRent, String contactName, Instant now) {
        BigDecimal proposed = n.proposedRent() == null ? currentRent : n.proposedRent();
        Head h = head(l, "Notice", "Lease expiry and offer to renew", n.number(), null, List.of(Fact.of("Given", PropertyDocFormat.date(n.givenOn())), Fact.of("Lease ends", PropertyDocFormat.date(termEnd))), now,
                fingerprintOf(n.number() + termEnd + proposed));
        List<String> intro = List.of("Your fixed-term lease for " + t.unitLabel() + " ends on " + PropertyDocFormat.longDate(termEnd) + ".",
                "Unless you and the landlord agree otherwise, the lease then carries on from month to month on the same terms, and either side can end it on 20 business days' written notice.");
        List<Option> options = List.of(
                new Option("1", "Renew the lease", "Sign a new term from " + PropertyDocFormat.longDate(termEnd.plusDays(1)) + ". The rent would be " + PropertyDocFormat.money(proposed) + " a month."),
                new Option("2", "Carry on month to month", "Do nothing. The rent stays at " + PropertyDocFormat.money(currentRent) + " until a new rent is agreed."),
                new Option("3", "Move out", "Tell us in writing and hand the unit back on or before " + PropertyDocFormat.longDate(termEnd) + "."));
        return new NoticeDoc(h, t.party("To"), List.of(new Line("Lease", t.leaseRef()), new Line("Unit", t.unitLabel())), "Your lease ends on " + PropertyDocFormat.longDate(termEnd),
                "Dear " + t.name(), intro, List.of(new KeyFact("Lease ends", PropertyDocFormat.date(termEnd), null, "warn")), options,
                List.of("Please tell us which option you want. If you have questions, contact " + (contactName == null ? "us" : contactName) + "."), "Yours sincerely",
                List.of(new Signature("For the landlord", l.name(), null)), null, "Consumer Protection Act section 14(2)(c).");
    }

    public static NoticeDoc breachNotice(Landlord l, Lessee t, DepositDtos.NoticeResponse n, Instant now) {
        Head h = head(l, "Notice", "Notice of breach", n.number(), null, List.of(Fact.of("Given", PropertyDocFormat.date(n.givenOn())), new Fact("Remedy by", PropertyDocFormat.date(n.effectiveDate()), "warn")), now,
                fingerprintOf(n.number() + n.details() + n.effectiveDate()));
        return new NoticeDoc(h, t.party("To"), List.of(new Line("Lease", t.leaseRef()), new Line("Unit", t.unitLabel())), "You have breached the lease",
                "Dear " + t.name(), List.of("We are giving you notice that you have not kept to the lease:", n.details() == null ? "" : n.details()),
                List.of(new KeyFact("Put this right by", PropertyDocFormat.date(n.effectiveDate()), "20 business days from this notice", "bad")), List.of(),
                List.of("If the breach is not put right by that date, the landlord may cancel the lease."), "Yours sincerely",
                List.of(new Signature("For the landlord", l.name(), null)), null, "Consumer Protection Act section 14(2)(b)(ii).");
    }

    // ── D-09 Arrears report ─────────────────────────────────────────────────

    public static ReportDoc arrears(Landlord l, List<ArrearsRow> rows, LocalDate today, Instant now) {
        BigDecimal total = rows.stream().map(ArrearsRow::overdue).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal current = rows.stream().map(ArrearsRow::current).reduce(BigDecimal.ZERO, BigDecimal::add);
        Map<String, List<ArrearsRow>> by = new LinkedHashMap<>();
        for (ArrearsRow r : rows) by.computeIfAbsent(label(r.bucket()), k -> new ArrayList<>()).add(r);
        List<ReportGroup> groups = new ArrayList<>();
        by.forEach((b, list) -> {
            List<List<Cell>> cells = new ArrayList<>();
            for (ArrearsRow r : list) cells.add(List.of(Cell.of(r.lessee()), Cell.of(r.unit()), Cell.num(String.valueOf(r.oldestDaysOverdue())),
                    Cell.num(PropertyDocFormat.money(r.current())), new Cell(PropertyDocFormat.money(r.overdue()), "num b ink-bad")));
            BigDecimal sub = list.stream().map(ArrearsRow::overdue).reduce(BigDecimal.ZERO, BigDecimal::add);
            groups.add(new ReportGroup(b, cells, List.of(Cell.of("Subtotal"), Cell.of(""), Cell.of(""), Cell.of(""), new Cell(PropertyDocFormat.money(sub), "num b"))));
        });
        String number = "AR-" + today;
        Head h = head(l, "Report", "Arrears", number, null, List.of(Fact.of("As at", PropertyDocFormat.date(today)), new Fact("Overdue", PropertyDocFormat.money(total), total.signum() > 0 ? "bad" : null)), now,
                fingerprintOf(number + total + rows.size()));
        return new ReportDoc(h, List.of(new Tile("Overdue", PropertyDocFormat.money(total), rows.size() + " tenants", total.signum() > 0 ? "bad" : "ok"),
                new Tile("Not yet due", PropertyDocFormat.money(current), "On the same tenants", null)),
                List.of(new Column("Tenant", "", "width:30%"), new Column("Unit", "", "width:26%"), new Column("Days late", "num", "width:12%"),
                        new Column("Not yet due", "num", "width:14%"), new Column("Overdue", "num", "width:18%")),
                groups, List.of(Cell.of("Total"), Cell.of(""), Cell.of(""), Cell.num(PropertyDocFormat.money(current)), new Cell(PropertyDocFormat.money(total), "num b")),
                "Overdue means past the due date plus any grace days. Charges not yet due are shown separately and are not arrears.");
    }

    private static String label(String bucket) {
        return switch (bucket) {
            case "D1_30" -> "1–30 days late";
            case "D31_60" -> "31–60 days late";
            case "D61_90" -> "61–90 days late";
            case "D90_PLUS" -> "Over 90 days late";
            default -> "Not yet due";
        };
    }
}
