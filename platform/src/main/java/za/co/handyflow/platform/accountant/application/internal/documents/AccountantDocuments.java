package za.co.handyflow.platform.accountant.application.internal.documents;

import za.co.handyflow.platform.accountant.application.internal.documents.AccDocModels.*;
import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import static za.co.handyflow.platform.accountant.application.internal.documents.AccDocKit.*;
import static za.co.handyflow.platform.accountant.application.internal.documents.AccDocRules.*;
import static za.co.handyflow.platform.shared.document.DocumentFormat.date;
import static za.co.handyflow.platform.shared.document.DocumentFormat.money;
import static za.co.handyflow.platform.shared.document.DocumentFormat.qty;
import static za.co.handyflow.platform.shared.document.DocumentFormat.shortDate;

/**
 * The Accountant module's printed documents, as complete HTML pages for the shared OpenHTMLtoPDF renderer:
 * invoice / tax invoice / fee note, credit note, client statement, group statement, receipt, engagement letter and
 * trial balance. Pure functions of their inputs.
 */
public final class AccountantDocuments {

    private AccountantDocuments() {}

    /** The pass-through template ({@code documents/accountant-document.html}) the pages are printed with. */
    public static final String TEMPLATE = "accountant-document";

    // ═════════════════════════════════════════════════════════════════════════
    // Invoice, tax invoice or fee note
    // ═════════════════════════════════════════════════════════════════════════

    public static String invoice(Invoice in, Firm firm, DocumentBranding brand) {
        BigDecimal paid = sum(in.payments().stream().map(Payment::amount).toList());
        BigDecimal balance = balance(in.total(), paid);
        BigDecimal credit = credit(in.total(), paid);
        Heading heading = invoiceHeading(in.recordedTaxInvoice(), in.vat(), in.practiceVatRegistered(),
                in.separateTaxInvoiceNumber(), in.separateTaxInvoiceDate() == null ? null : date(in.separateTaxInvoiceDate()));
        Status st = invoiceStatus(in.recordedTaxInvoice() ? "ISSUED" : in.status(), in.dueDate(), balance, in.today());
        boolean taxInvoice = "Tax invoice".equals(heading.title());
        boolean showVat = in.vat() != null && in.vat().signum() > 0 || taxInvoice;

        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, firm));
        b.append(titleBlock(heading.title(), in.number(), st.pill(), st.tone()));

        List<Fact> meta = new ArrayList<>();
        meta.add(new Fact(taxInvoice ? "Date of issue" : "Invoice date", date(in.issueDate())));
        if (!in.recordedTaxInvoice() && in.dueDate() != null) meta.add(new Fact("Due date", date(in.dueDate())));
        meta.add(new Fact("Payment reference", in.number()));
        meta.add(in.recordedTaxInvoice() ? new Fact("Total", money(in.total())) : new Fact("Balance due", money(balance)));
        b.append(metaStrip(meta, true));

        b.append(cards(taxInvoice ? "Supplier" : "From", firmParty(firm), taxInvoice ? "Recipient" : "Bill to", clientParty(in.client())));

        boolean fixedFee = linesDifferFromSubtotal(in.items(), in.subtotal());
        b.append(sectionHeading(fixedFee ? "Professional fees" : "Services"));
        if (fixedFee) {
            String desc = "Professional fees as agreed\n" + (in.items().isEmpty() ? "Fixed fee" : "Fixed fee for the work listed below");
            if (showVat)
                b.append(table(List.of("Description", "Qty", "Fee", "VAT", "Amount"), new int[]{52, 8, 15, 9, 16},
                        new boolean[]{false, true, true, true, true},
                        List.of(List.of(desc, "1", money(in.subtotal()), pctOf(in.items()), money(in.subtotal()))), null));
            else
                b.append(table(List.of("Description", "Qty", "Fee", "Amount"), new int[]{57, 10, 16, 17},
                        new boolean[]{false, true, true, true},
                        List.of(List.of(desc, "1", money(in.subtotal()), money(in.subtotal()))), null));
            if (!in.items().isEmpty()) {
                b.append(sectionHeading("Work covered by this fee"));
                List<List<String>> work = new ArrayList<>();
                for (Item i : in.items()) work.add(List.of(withDetail(i), hours(i)));
                b.append(table(List.of("Work done", "Time"), new int[]{84, 16}, new boolean[]{false, true}, work, null));
            }
        } else {
            List<List<String>> rows = new ArrayList<>();
            for (Item i : in.items()) {
                List<String> r = new ArrayList<>(List.of(withDetail(i), hours(i), money(i.unitPrice())));
                if (showVat) r.add(i.vatRate() == null ? "" : pct(i.vatRate()));
                r.add(money(i.amount()));
                rows.add(r);
            }
            if (showVat)
                b.append(table(List.of("Description", "Qty", "Rate", "VAT", "Amount"), new int[]{52, 10, 15, 8, 15},
                        new boolean[]{false, true, true, true, true}, rows, null));
            else
                b.append(table(List.of("Description", "Qty", "Rate", "Amount"), new int[]{57, 10, 16, 17},
                        new boolean[]{false, true, true, true}, rows, null));
        }

        List<Fact> rows = new ArrayList<>();
        rows.add(new Fact(showVat ? "Subtotal (excl. VAT)" : "Subtotal", money(in.subtotal())));
        if (showVat) rows.add(new Fact(vatLabel(in.items()), money(in.vat())));
        Fact grand = new Fact(showVat ? "Total (incl. VAT)" : "Total", money(in.total()));
        List<Fact> after = new ArrayList<>();
        for (Payment p : in.payments())
            after.add(new Fact(AccDocRules.CREDIT_METHOD.equals(p.method())
                    ? "Credited " + shortDate(p.date()) + (blank(p.reference()) ? "" : " · " + p.reference())
                    : "Paid " + shortDate(p.date()) + (blank(p.method()) ? "" : " · " + methodLabel(p.method())), money(p.amount().negate())));
        if (credit.signum() > 0) after.add(new Fact("In credit", money(credit)));
        Fact due = in.recordedTaxInvoice() ? null : new Fact(in.payments().isEmpty() ? "Amount due" : "Balance due", money(balance));

        String left;
        if (in.recordedTaxInvoice()) left = "";
        else if (balance.signum() == 0 && !"DRAFT".equalsIgnoreCase(in.status()))
            left = panel("Paid in full", List.of(new Fact("Thank you", "We have received payment in full.")), null);
        else left = payPanel(firm, in.number(), in.dueDate());
        // Terms and the tax-invoice pointer sit under the payment panel, beside the totals, so they never spill onto a page of their own.
        String terms = blank(firm.paymentTerms()) || in.recordedTaxInvoice() ? "" : firm.paymentTerms().trim() + " ";
        left = left + (blank(heading.legalNote()) ? "" : "<div class=\"note\"><div class=\"lbl\">For VAT purposes</div><p>" + esc(heading.legalNote()) + "</p></div>")
                + "<div class=\"small mt10\">" + esc(terms) + "Amounts are in South African rand.</div>";
        b.append(totalsBlock(left, rows, grand, after, due));
        b.append(note("Notes", in.notes()));

        return page(heading.title() + " " + in.number(), brand, heading.title() + " " + in.number(),
                firm.footerLine(), st.watermark(), b.toString());
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Credit note
    // ═════════════════════════════════════════════════════════════════════════

    public static String creditNote(CreditNote in, Firm firm, DocumentBranding brand) {
        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, firm));
        b.append(titleBlock("Credit note", in.number(), "CREDIT", "accent"));
        b.append(metaStrip(List.of(
                new Fact("Date of issue", date(in.issueDate())),
                new Fact("Against tax invoice", in.originalNumber()),
                new Fact("Tax invoice date", date(in.originalDate())),
                new Fact("Total credited", money(in.total()))), true));
        b.append(cards("Supplier", in.supplierAsIssued(), "Recipient", clientParty(in.recipient())));
        b.append("<div class=\"mt10\">").append(panelHtml("Reason for this credit note", prose(in.reason()))).append("</div>");

        b.append(sectionHeading("Credit"));
        List<List<String>> rows = new ArrayList<>();
        for (Item i : in.items()) rows.add(List.of(withDetail(i), money(i.amount()), i.vatRate() == null ? "" : pct(i.vatRate())));
        b.append(table(List.of("Description", "Amount (excl. VAT)", "VAT rate"), new int[]{62, 24, 14},
                new boolean[]{false, true, true}, rows, null));

        b.append(totalsBlock("", List.of(new Fact("Value of the credit (excl. VAT)", money(in.subtotal())),
                new Fact("VAT credited", money(in.vat()))), new Fact("Total credited", money(in.total())), List.of(), null));
        b.append(note("About this credit note", "This credit note reduces the value of tax invoice " + in.originalNumber()
                + ". Keep it with that tax invoice for your VAT records."));
        return page("Credit note " + in.number(), brand, "Credit note " + in.number(), firm.footerLine(), null, b.toString());
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Client statement
    // ═════════════════════════════════════════════════════════════════════════

    public static String statement(Statement in, Firm firm, DocumentBranding brand) {
        List<BigDecimal> run = running(in.openingBalance(), in.lines());
        BigDecimal closing = run.isEmpty() ? nz(in.openingBalance()) : run.get(run.size() - 1);
        BigDecimal[] age = ageing(in.openItems(), in.statementDate());
        BigDecimal overdue = age[1].add(age[2]).add(age[3]).add(age[4]);
        BigDecimal due = closing.signum() > 0 ? closing : BigDecimal.ZERO;

        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, firm));
        String pillText = due.signum() == 0 ? "NOTHING DUE" : overdue.signum() > 0 ? "OVERDUE " + money(overdue) : "UP TO DATE";
        b.append(titleBlock("Statement", "Account " + in.accountNumber(), pillText,
                due.signum() == 0 ? "ok" : overdue.signum() > 0 ? "bad" : "neutral"));
        b.append(metaStrip(List.of(
                new Fact("Statement date", date(in.statementDate())),
                new Fact("Period", shortDate(in.from()) + " – " + shortDate(in.to())),
                new Fact("Overdue", money(overdue)),
                new Fact(closing.signum() < 0 ? "In credit" : "Amount due", money(closing.abs()))), true));

        BigDecimal invoiced = sum(in.lines().stream().map(StatementLine::debit).toList());
        BigDecimal received = sum(in.lines().stream().map(StatementLine::credit).toList());
        Party summary = new Party("Account summary", List.of(), List.of(
                new Fact("Opening balance", money(in.openingBalance())),
                new Fact("Fees invoiced", money(invoiced)),
                new Fact("Payments received", money(received.negate())),
                new Fact("Closing balance", money(closing))));
        b.append(cards("Statement for", clientParty(in.client()), "This period", summary));

        b.append(sectionHeading("Ageing"));
        b.append(ageingTable(age, due));

        b.append(sectionHeading("Transactions"));
        List<List<String>> rows = new ArrayList<>();
        rows.add(List.of(shortDate(in.from()), "", "Opening balance", "", "", money(in.openingBalance())));
        for (int i = 0; i < in.lines().size(); i++) {
            StatementLine l = in.lines().get(i);
            rows.add(List.of(shortDate(l.date()), nv(l.reference()), nv(l.description()),
                    nz(l.debit()).signum() == 0 ? "" : money(l.debit()),
                    nz(l.credit()).signum() == 0 ? "" : money(l.credit()), money(run.get(i))));
        }
        List<Boolean> strong = new ArrayList<>();
        strong.add(true);
        for (int i = 0; i < in.lines().size(); i++) strong.add(false);
        rows.add(List.of(shortDate(in.to()), "", "Closing balance", money(invoiced), money(received), money(closing)));
        strong.add(true);
        b.append(table(List.of("Date", "Reference", "Description", "Debit", "Credit", "Balance"),
                new int[]{13, 17, 31, 13, 13, 13}, new boolean[]{false, false, false, true, true, true}, rows, strong));

        if (due.signum() > 0) {
            b.append("<table class=\"tot-wrap\"><tr><td class=\"tot-l\">").append(payPanel(firm, null, null))
                    .append("</td><td class=\"tot-r\">")
                    .append(note("Please note", "Use the fee note number as the reference for each payment. "
                            + "Payments received after the statement date are not shown."))
                    .append("</td></tr></table>");
            b.append(remittance(in.client().legalName(), in.accountNumber(), in.statementDate(), due, in.openItems(), firm));
        }
        return page("Statement " + in.client().legalName(), brand, "Statement · " + date(in.statementDate()),
                firm.footerLine(), null, b.toString());
    }

    private static String ageingTable(BigDecimal[] age, BigDecimal total) {
        StringBuilder h = new StringBuilder("<table class=\"ageing\"><tr>");
        for (int i = 0; i < BUCKETS.size(); i++) {
            boolean late = i > 0 && age[i].signum() > 0;
            h.append("<td").append(late ? " class=\"hl\"" : "").append("><div class=\"lbl\">").append(esc(BUCKETS.get(i)))
                    .append("</div><div class=\"b").append(late ? " bad" : "").append("\">").append(esc(money(age[i]))).append("</div></td>");
        }
        h.append("<td class=\"accent-soft\"><div class=\"lbl\">Total due</div><div class=\"b\">").append(esc(money(total))).append("</div></td>");
        h.append("</tr></table>");
        return h.toString();
    }

    private static String remittance(String clientName, String account, LocalDate asOf, BigDecimal due, List<OpenItem> open, Firm firm) {
        StringBuilder h = new StringBuilder("<div class=\"cut\">");
        h.append("<table><tr><td><div class=\"lbl\">Remittance advice</div><div class=\"small\">Detach and send with your payment, or email it to ")
                .append(esc(blank(firm.email()) ? firm.name() : firm.email())).append(".</div></td>")
                .append("<td class=\"r\"><div class=\"b\">").append(esc(firm.name())).append("</div></td></tr></table>");
        h.append("<table class=\"rem mt4\"><tr><td class=\"k\">From</td><td class=\"v\">").append(esc(clientName))
                .append("</td><td class=\"k\">Statement date</td><td class=\"v\">").append(esc(date(asOf))).append("</td></tr>")
                .append("<tr><td class=\"k\">Account</td><td class=\"v\">").append(esc(account))
                .append("</td><td class=\"k\">Amount due</td><td class=\"v\">").append(esc(money(due))).append("</td></tr></table>");
        List<List<String>> rows = new ArrayList<>();
        for (OpenItem i : open) {
            BigDecimal bal = balance(i.total(), i.paid());
            if (bal.signum() == 0) continue;
            rows.add(List.of(i.number(), shortDate(i.date()), shortDate(i.due()), money(bal), ""));
        }
        h.append(table(List.of("Fee note", "Date", "Due", "Balance", "Amount paid"), new int[]{26, 18, 18, 19, 19},
                new boolean[]{false, false, false, true, true}, rows, null));
        h.append("<table class=\"rem mt10\"><tr><td class=\"k\">Total paid</td><td class=\"v\">R ____________________</td>")
                .append("<td class=\"k\">Date paid</td><td class=\"v\">____________________</td></tr></table>");
        h.append("</div>");
        return h.toString();
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Group statement
    // ═════════════════════════════════════════════════════════════════════════

    public static String groupStatement(GroupStatement in, Firm firm, DocumentBranding brand) {
        List<OpenItem> all = new ArrayList<>();
        for (GroupMember m : in.members()) all.addAll(m.openItems());
        BigDecimal[] age = ageing(all, in.asOf());
        BigDecimal total = sum(List.of(age));
        BigDecimal overdue = total.subtract(age[0]);

        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, firm));
        b.append(titleBlock("Group statement", in.groupName(), overdue.signum() > 0 ? "OVERDUE " + money(overdue) : total.signum() == 0 ? "NOTHING DUE" : "UP TO DATE",
                overdue.signum() > 0 ? "bad" : "ok"));
        b.append(metaStrip(List.of(new Fact("As at", date(in.asOf())), new Fact("Clients", String.valueOf(in.members().size())),
                new Fact("Overdue", money(overdue)), new Fact("Total due", money(total))), true));

        b.append(sectionHeading("Ageing"));
        b.append(ageingTable(age, total));

        b.append(sectionHeading("By client"));
        List<List<String>> rows = new ArrayList<>();
        List<Boolean> strong = new ArrayList<>();
        for (GroupMember m : in.members()) {
            BigDecimal[] a = ageing(m.openItems(), in.asOf());
            rows.add(List.of(m.clientName(), money(a[0]), money(a[1]), money(a[2]), money(a[3].add(a[4])), money(sum(List.of(a)))));
            strong.add(false);
        }
        rows.add(List.of("Total", money(age[0]), money(age[1]), money(age[2]), money(age[3].add(age[4])), money(total)));
        strong.add(true);
        b.append(table(List.of("Client", "Current", "1–30", "31–60", "61+", "Balance"), new int[]{30, 14, 14, 14, 14, 14},
                new boolean[]{false, true, true, true, true, true}, rows, strong));

        for (GroupMember m : in.members()) {
            List<List<String>> lines = new ArrayList<>();
            for (OpenItem i : m.openItems()) {
                BigDecimal bal = balance(i.total(), i.paid());
                if (bal.signum() == 0) continue;
                long late = Math.max(0, ChronoUnit.DAYS.between(i.due(), in.asOf()));
                lines.add(List.of(i.number(), shortDate(i.date()), shortDate(i.due()), late == 0 ? "—" : late + " days",
                        money(i.total()), money(nz(i.paid())), money(bal)));
            }
            if (lines.isEmpty()) continue;
            b.append(sectionHeading(m.clientName()));
            b.append(table(List.of("Fee note", "Date", "Due", "Overdue", "Total", "Paid", "Balance"), new int[]{18, 13, 13, 12, 15, 14, 15},
                    new boolean[]{false, false, false, true, true, true, true}, lines, null));
        }
        b.append(note("Please note", "Each fee note remains payable by the client named on it; this statement brings them together for convenience."
                + (in.someClientsHidden() ? " Some clients in this group are not shown because you do not have access to them." : "")));
        if (total.signum() > 0) b.append("<div class=\"mt10\">").append(payPanel(firm, null, null)).append("</div>");
        return page("Group statement " + in.groupName(), brand, "Group statement · " + in.groupName(), firm.footerLine(), null, b.toString());
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Receipt
    // ═════════════════════════════════════════════════════════════════════════

    public static String receipt(Receipt in, Firm firm, DocumentBranding brand) {
        BigDecimal remaining = balance(in.feeNoteTotal(), nz(in.paidBefore()).add(nz(in.amount())));
        boolean full = remaining.signum() == 0;
        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, firm));
        b.append(titleBlock("Receipt", in.number(), full ? "PAID IN FULL" : "PART PAYMENT", full ? "ok" : "warn"));
        b.append(metaStrip(List.of(new Fact("Date received", date(in.paymentDate())),
                new Fact("Method", blank(in.method()) ? "—" : methodLabel(in.method())),
                new Fact("Your reference", blank(in.reference()) ? "—" : in.reference()),
                new Fact("Amount received", money(in.amount()))), true));
        Party applied = new Party("Fee note " + in.feeNoteNumber(), List.of("Dated " + date(in.feeNoteDate())), List.of(
                new Fact("Fee note total", money(in.feeNoteTotal())),
                new Fact("Paid before", money(nz(in.paidBefore()))),
                new Fact("This payment", money(in.amount())),
                new Fact("Balance remaining", money(remaining))));
        b.append(cards("Received from", clientParty(in.client()), "Applied to", applied));
        b.append("<div class=\"stamp\"><table><tr><td><div class=\"b\" style=\"font-size:11pt\">Received with thanks</div>")
                .append("<div class=\"muted\">").append(esc(money(in.amount()))).append(" from ").append(esc(in.client().legalName()))
                .append(" on ").append(esc(date(in.paymentDate()))).append(".</div></td><td class=\"r\" style=\"vertical-align:middle\">")
                .append(blank(in.recordedBy()) ? "" : "<div class=\"small\">Recorded by</div><div class=\"b\">" + esc(in.recordedBy()) + "</div>")
                .append("</td></tr></table></div>");
        b.append("<div class=\"small mt10\">This receipt confirms money received. It is not a tax invoice.</div>");
        return page("Receipt " + in.number(), brand, "Receipt " + in.number(), firm.footerLine(), null, b.toString());
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Engagement letter
    // ═════════════════════════════════════════════════════════════════════════

    public static String engagementLetter(Letter in, Firm firm, DocumentBranding brand) {
        Status st = letterStatus(in.status());
        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, firm));

        b.append("<table class=\"mt10\" style=\"margin-top:18pt\"><tr><td style=\"width:60%\">");
        b.append("<div class=\"party\">").append(esc(in.client().legalName())).append("</div>");
        if (in.client().tradingAs() != null) b.append("<div class=\"muted\">Trading as ").append(esc(in.client().tradingAs())).append("</div>");
        for (String l : in.client().addressLines()) b.append("<div class=\"muted\">").append(esc(l)).append("</div>");
        b.append("</td><td class=\"r\"><div>").append(esc(date(in.letterDate()))).append("</div>")
                .append("<div class=\"muted\">Our ref: EL-").append(in.version()).append("</div>")
                .append("<div class=\"mt4\">").append(pill(st.pill(), st.tone())).append("</div></td></tr></table>");

        b.append("<div style=\"margin-top:18pt\" class=\"doc-type accent-text\">Engagement letter</div>");
        b.append("<div class=\"doc-no\">").append(esc(in.title())).append("</div>");

        List<LetterSection> sections = letterSections(in.text());
        // The closing words (the last section, or the last two when the final one has no heading) stay on the page
        // with the signatures, so a signature block is never left on a page of its own.
        int tail = sections.isEmpty() ? 0 : sections.get(sections.size() - 1).heading() == null && sections.size() > 1 ? 2 : 1;
        b.append("<div class=\"letter\" style=\"margin-top:10pt\">");
        for (int i = 0; i < sections.size() - tail; i++) b.append(letterSection(sections.get(i)));
        b.append("</div>");
        b.append("<div class=\"keep\"><div class=\"letter\">");
        for (int i = Math.max(0, sections.size() - tail); i < sections.size(); i++) b.append(letterSection(sections.get(i)));
        b.append("</div>");

        if ("ACCEPTED".equalsIgnoreCase(in.status()) && !blank(in.acceptedByName())) {
            b.append("<div class=\"stamp\"><div class=\"lbl ok\">Acceptance recorded</div><div><span class=\"b\">")
                    .append(esc(in.acceptedByName())).append("</span> accepted this letter")
                    .append(blank(in.acceptedMethod()) ? "" : " by " + esc(in.acceptedMethod().toLowerCase().replace('_', ' ')))
                    .append(in.acceptedOn() == null ? "" : " on " + esc(date(in.acceptedOn()))).append(".</div></div>");
        } else if ("DECLINED".equalsIgnoreCase(in.status())) {
            b.append("<div class=\"stamp\"><div class=\"lbl bad\">Declined</div>").append(prose(in.declineReason())).append("</div>");
        }

        b.append("<table class=\"sign\" style=\"margin-top:4pt\"><tr>")
                .append("<td style=\"width:47%\"><div class=\"lbl\">For ").append(esc(firm.name())).append("</div>")
                .append(signLines("Signature", "Name", "Date")).append("</td><td style=\"width:6%\"></td>")
                .append("<td style=\"width:47%\"><div class=\"lbl\">Accepted for ").append(esc(in.client().legalName())).append("</div>")
                .append(signLines("Signature", "Name and capacity", "Date")).append("</td></tr></table></div>");
        return page("Engagement letter EL-" + in.version(), brand, "Engagement letter · " + in.client().legalName(),
                firm.footerLine(), st.watermark(), b.toString());
    }

    private static String letterSection(LetterSection s) {
        return (s.heading() == null ? "" : "<h3>" + esc(s.heading()) + "</h3>") + prose(s.body());
    }

    private static String signLines(String... labels) {
        StringBuilder h = new StringBuilder("<table>");
        for (String l : labels) h.append("<tr><td><div class=\"line\">").append(esc(l)).append("</div></td></tr>");
        return h.append("</table>").toString();
    }

    // ═════════════════════════════════════════════════════════════════════════
    // Trial balance
    // ═════════════════════════════════════════════════════════════════════════

    public static String trialBalance(TrialBalance in, Firm firm, DocumentBranding brand) {
        YearState ys = in.yearState();
        Status st = yearStatus(ys == null ? null : ys.status());
        LocalDate end = monthEnd(in.year(), in.month());

        BigDecimal dr = BigDecimal.ZERO, cr = BigDecimal.ZERO;
        int hidden = 0;
        List<List<String>> rows = new ArrayList<>();
        List<Boolean> strong = new ArrayList<>();
        for (var type : TYPE_ORDER.entrySet()) {
            BigDecimal tDr = BigDecimal.ZERO, tCr = BigDecimal.ZERO;
            int count = 0;
            for (TbLine l : in.lines()) {
                if (!type.getKey().equalsIgnoreCase(nv(l.type()))) continue;
                if (in.hideZeroLines() && zeroLine(l)) { hidden++; continue; }
                BigDecimal[] dc = drCr(l.closing());
                rows.add(List.of(nv(l.code()), nv(l.name()), money(nz(l.opening())), money(nz(l.debits())), money(nz(l.credits())),
                        dc[0].signum() == 0 ? "" : money(dc[0]), dc[1].signum() == 0 ? "" : money(dc[1])));
                strong.add(false);
                tDr = tDr.add(dc[0]); tCr = tCr.add(dc[1]);
                count++;
            }
            if (count > 0) {
                rows.add(List.of("", "Total " + type.getValue().toLowerCase(), "", "", "", money(tDr), money(tCr)));
                strong.add(true);
            }
            dr = dr.add(tDr); cr = cr.add(tCr);
        }
        // Accounts with a type outside the five standard ones are still printed, never dropped.
        for (TbLine l : in.lines()) {
            if (TYPE_ORDER.containsKey(nv(l.type()).toUpperCase())) continue;
            BigDecimal[] dc = drCr(l.closing());
            rows.add(List.of(nv(l.code()), nv(l.name()), money(nz(l.opening())), money(nz(l.debits())), money(nz(l.credits())),
                    dc[0].signum() == 0 ? "" : money(dc[0]), dc[1].signum() == 0 ? "" : money(dc[1])));
            strong.add(false);
            dr = dr.add(dc[0]); cr = cr.add(dc[1]);
        }
        BigDecimal diff = dr.subtract(cr);
        rows.add(List.of("", "Trial balance totals", "", "", "", money(dr), money(cr)));
        strong.add(true);

        StringBuilder b = new StringBuilder();
        b.append(letterhead(brand, firm));
        b.append(titleBlock("Trial balance", in.client().legalName(), st.pill(), st.tone()));
        b.append(metaStrip(List.of(
                new Fact("Month ended", date(end)),
                new Fact("Financial year", ys == null || blank(ys.yearLabel()) ? "—" : ys.yearLabel()),
                new Fact("Accounts shown", String.valueOf(in.lines().size() - hidden)),
                new Fact(diff.signum() == 0 ? "Balanced" : "Out of balance", diff.signum() == 0 ? money(dr) : money(diff.abs()))), true));

        b.append(sectionHeading("Balances at " + date(end)));
        b.append(table(List.of("Code", "Account", "Opening", "Debits", "Credits", "Closing Dr", "Closing Cr"),
                new int[]{8, 28, 13, 13, 13, 12, 13}, new boolean[]{false, false, true, true, true, true, true}, rows, strong));
        b.append("<div class=\"small mt4\">Opening is the balance at the start of the month (debit positive). Debits and credits are the month's posted journals.")
                .append(hidden > 0 ? " " + hidden + " account" + (hidden == 1 ? "" : "s") + " with no balance and no movement are not shown." : "")
                .append("</div>");
        if (diff.signum() != 0)
            b.append("<div class=\"stamp bad\"><span class=\"b\">The trial balance does not balance.</span> Debits exceed credits by ")
                    .append(esc(money(diff))).append(" (negative means credits exceed debits). Check for journals posted to accounts outside this chart.</div>");

        b.append(sectionHeading("Review"));
        b.append("<table class=\"grid\"><thead><tr><th style=\"width:24%\">Step</th><th style=\"width:46%\">By</th><th style=\"width:30%\">Date</th></tr></thead><tbody>")
                .append(reviewRow("Prepared", ys == null ? null : ys.preparedBy(), ys == null ? null : ys.preparedOn()))
                .append(reviewRow("Reviewed", ys == null ? null : ys.reviewedBy(), ys == null ? null : ys.reviewedOn()))
                .append(reviewRow("Signed off", ys == null ? null : ys.signedBy(), ys == null ? null : ys.signedOn()))
                .append("</tbody></table>");
        b.append("<div class=\"small mt10\">Printed ").append(esc(date(in.printedOn()))).append(". Unposted journals are not included.</div>");
        return page("Trial balance " + in.client().legalName(), brand, "Trial balance · " + in.client().legalName() + " · " + shortDate(end),
                firm.footerLine(), st.watermark(), b.toString());
    }

    private static String reviewRow(String step, String by, LocalDate on) {
        return "<tr><td class=\"b\">" + esc(step) + "</td><td>" + (blank(by) ? "<span class=\"muted\">Not yet</span>" : esc(by))
                + "</td><td>" + (on == null ? "" : esc(date(on))) + "</td></tr>";
    }

    // ═════════════════════════════════════════════════════════════════════════
    // shared pieces
    // ═════════════════════════════════════════════════════════════════════════

    static Party clientParty(Client c) {
        List<String> lines = new ArrayList<>();
        if (c.tradingAs() != null) lines.add("Trading as " + c.tradingAs());
        lines.addAll(c.addressLines());
        List<Fact> facts = new ArrayList<>();
        if (!blank(c.registrationNumber())) facts.add(new Fact("Reg. no.", c.registrationNumber()));
        if (!blank(c.vatNumber())) facts.add(new Fact("VAT no.", c.vatNumber()));
        if (!blank(c.taxReference())) facts.add(new Fact("Tax ref.", c.taxReference()));
        return new Party(nv(c.legalName()), lines, facts);
    }

    static Party firmParty(Firm f) {
        List<Fact> facts = new ArrayList<>();
        if (!blank(f.vatNumber())) facts.add(new Fact("VAT no.", f.vatNumber()));
        if (!blank(f.registrationNumber())) facts.add(new Fact("Reg. no.", f.registrationNumber()));
        return new Party(nv(f.name()), f.addressLines(), facts);
    }

    static String payPanel(Firm firm, String reference, LocalDate due) {
        if (!firm.hasBank()) {
            List<Fact> rows = new ArrayList<>();
            if (!blank(firm.email())) rows.add(new Fact("Email", firm.email()));
            if (!blank(firm.phone())) rows.add(new Fact("Phone", firm.phone()));
            if (!blank(reference)) rows.add(new Fact("Reference", reference));
            return panel("How to pay", rows, "Please contact us for our banking details.");
        }
        List<Fact> rows = new ArrayList<>();
        rows.add(new Fact("Bank", firm.bankName()));
        rows.add(new Fact("Account name", blank(firm.bankAccountHolder()) ? firm.name() : firm.bankAccountHolder()));
        rows.add(new Fact("Account no.", firm.bankAccountNumber()));
        if (!blank(firm.bankBranchCode())) rows.add(new Fact("Branch code", firm.bankBranchCode()));
        rows.add(new Fact("Reference", blank(reference) ? "Your fee note number" : reference));
        String foot = due == null ? "Please use the reference so we can match your payment."
                : "Please pay by " + date(due) + " and use the reference so we can match your payment.";
        return panel("How to pay", rows, foot);
    }

    private static String withDetail(Item i) {
        return blank(i.detail()) ? nv(i.description()) : nv(i.description()) + "\n" + i.detail();
    }

    private static String hours(Item i) {
        if (i.quantity() == null) return "";
        return qty(i.quantity()) + (blank(i.unit()) ? "" : " " + i.unit());
    }

    private static String pctOf(List<Item> items) {
        String l = vatLabel(items);
        return l.startsWith("VAT at ") ? l.substring(7) : "";
    }

    static String methodLabel(String m) {
        if (blank(m)) return "";
        return switch (m.trim().toUpperCase()) {
            case "EFT" -> "EFT";
            case "CASH" -> "Cash";
            case "CARD" -> "Card";
            case "CHEQUE" -> "Cheque";
            case "DEBIT_ORDER" -> "Debit order";
            default -> m.trim().substring(0, 1).toUpperCase() + m.trim().substring(1).toLowerCase().replace('_', ' ');
        };
    }

    private static String nv(String s) { return s == null ? "" : s; }
}
