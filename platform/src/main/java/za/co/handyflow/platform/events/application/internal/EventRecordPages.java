package za.co.handyflow.platform.events.application.internal;

import za.co.handyflow.platform.events.domain.model.Event;
import za.co.handyflow.platform.events.domain.model.EventGuest;
import za.co.handyflow.platform.events.dto.BudgetSummaryResponse;
import za.co.handyflow.platform.events.dto.CloseOutResponse;
import za.co.handyflow.platform.events.dto.RegistrationDashboardResponse;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentParts.Row;
import za.co.handyflow.platform.shared.document.QrImage;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.RecordDocument.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** What the event ticket and the close-out pack say, for the shared template; the words of the earlier papers. Pure: no repository, no clock, no PDF library. */
final class EventRecordPages {

    private EventRecordPages() {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale.ENGLISH);
    private static final DocumentBranding BRAND = DocumentBranding.of("HandyFlow Events", "NAVY", null, null, false);

    /** The code is the guest's own entry code, exactly as the check-in screen looks it up. It is not a public check of the document. */
    static RecordDocument ticket(Event event, EventGuest guest, String tierName) {
        List<String> under = new ArrayList<>();
        if (event.getStartDatetime() != null) under.add(event.getStartDatetime().format(DAY) + " at " + event.getStartDatetime().format(CLOCK));
        if (event.getVenueName() != null && !event.getVenueName().isBlank()) under.add(event.getVenueName());
        List<Fact> facts = new ArrayList<>(List.of(Fact.labelled("GUEST", dash(guest.getFullName())), Fact.labelled("TICKET #", dash(guest.getTicketNumber()))));
        if (tierName != null) facts.add(Fact.labelled("TIER", tierName));
        if (guest.getCompany() != null && !guest.getCompany().isBlank()) facts.add(Fact.labelled("COMPANY", guest.getCompany()));
        return new RecordDocument("Ticket " + guest.getTicketNumber(), BRAND, Head.titled("HandyFlow Events", event.getTitle(), under), List.of(
                new Facts(facts),
                new Code(QrImage.dataUri(guest.getQrCode()), "Present this code at the door"),
                Text.closing("Ticket " + guest.getTicketNumber() + " — valid for one entry only")), "", false, Paper.A5);
    }

    /** No guest names, emails or other personal information: counts and money only. */
    static RecordDocument closeOut(Event event, RegistrationDashboardResponse reg, CloseOutResponse c, Instant now) {
        StringBuilder meta = new StringBuilder(event.getEventNumber());
        if (event.getStartDatetime() != null) meta.append("  |  ").append(event.getStartDatetime().format(DATE_TIME));
        if (event.getVenueName() != null && !event.getVenueName().isBlank()) meta.append("  |  ").append(event.getVenueName());

        List<Block> b = new ArrayList<>();
        boolean completed = "COMPLETED".equals(c.status());
        b.add(new Notice(completed ? "Final position — event COMPLETED" : "INTERIM position — event is " + c.status() + ", figures are not final", completed ? Tone.GOOD : Tone.WARN));

        b.add(new Section(2, "1. Attendance reconciliation"));
        var a = c.attendance();
        b.add(new Pairs(List.of(new Row("Registered (live)", String.valueOf(a.registered())), new Row("Checked in", String.valueOf(a.checkedIn())),
                new Row("Registered but not checked in", String.valueOf(a.notCheckedIn())), new Row("Walk-ins (registered at the door)", String.valueOf(a.walkIns())),
                new Row("Cancelled registrations", String.valueOf(a.cancelled())), new Row("Tickets transferred to another person", String.valueOf(a.transferred())),
                new Row("Attendance rate", a.attendanceRatePercent() == null ? "n/a" : a.attendanceRatePercent().toPlainString() + "%")), true, true));

        b.add(new Section(2, "2. Registrations by ticket tier"));
        if (reg.tiers().isEmpty()) {
            b.add(Text.note("No ticket tiers were set up for this event."));
        } else {
            b.add(table(new double[]{34, 14, 12, 12, 14, 14}, new String[]{"Tier", "Price", "Sold", "Of", "Checked in", "List value"}, true,
                    reg.tiers().stream().map(r -> List.of(Cell.of(r.name()), Cell.of(money(r.price())), Cell.of(String.valueOf(r.sold())), Cell.of(String.valueOf(r.quantity())),
                            Cell.of(String.valueOf(r.checkedIn())), Cell.of(money(r.faceValueSold())))).toList(), null));
            b.add(Text.note("List value is price x tickets sold. Amounts staff recorded as received: " + money(reg.amountRecorded()) + " (not reconciled to a payment provider)."));
        }

        b.add(new Section(2, "3. Budget vs actual"));
        BudgetSummaryResponse m = c.budget();
        if ("NOT_STARTED".equals(m.budgetStatus()) && m.lines().isEmpty()) {
            b.add(Text.note("No budget was recorded for this event."));
        } else {
            b.add(Text.note("Budget status: " + m.budgetStatus()));
            b.add(table(new double[]{26, 14, 14, 14, 14, 18}, new String[]{"Line", "Planned", "Committed", "Invoiced", "Paid", "Variance"}, true,
                    m.lines().stream().map(l -> List.of(Cell.of(l.description() + " (" + l.category() + ")"), Cell.of(money(l.planned())), Cell.of(money(l.committed())), Cell.of(money(l.invoiced())),
                            Cell.of(money(l.paid())), new Cell(money(l.variance()), l.overBudget() ? Tone.BAD : Tone.PLAIN))).toList(),
                    List.of(Cell.of("TOTAL"), Cell.of(money(m.planned())), Cell.of(money(m.committed())), Cell.of(money(m.invoiced())), Cell.of(money(m.paid())), Cell.of(money(m.variance())))));
            b.add(new Pairs(List.of(new Row("Forecast final cost", money(m.forecast())), new Row("Still to pay", money(m.outstanding())),
                    new Row("Cost per registered guest", m.costPerRegistered() == null ? "n/a" : money(m.costPerRegistered())),
                    new Row("Cost per guest who attended", m.costPerCheckedIn() == null ? "n/a" : money(m.costPerCheckedIn()))), true, true));
            b.add(Text.note("Variance = planned minus forecast; negative means over budget. Amounts are as recorded (VAT inclusive or exclusive, consistently) and are tracked here, not in the accounting ledger."));
        }

        b.add(new Section(2, "4. Supplier balances"));
        if (c.suppliers().isEmpty()) b.add(Text.note("No approved supplier commitments."));
        else b.add(table(new double[]{34, 8, 15, 15, 14, 14}, new String[]{"Supplier", "No.", "Committed", "Invoiced", "Paid", "Outstanding"}, true,
                c.suppliers().stream().map(s -> List.of(Cell.of(s.vendorName()), Cell.of(String.valueOf(s.commitmentCount())), Cell.of(money(s.committed())), Cell.of(money(s.invoiced())),
                        Cell.of(money(s.paid())), new Cell(money(s.outstanding()), s.outstanding().signum() > 0 ? Tone.WARN : Tone.PLAIN))).toList(), null));

        b.add(new Section(2, "5. Close-out checklist"));
        b.add(table(new double[]{12, 44, 44}, new String[]{"Result", "Check", "Detail"}, false,
                c.checks().stream().map(k -> List.of(new Cell(k.passed() ? "PASS" : "OPEN", k.passed() ? Tone.GOOD : Tone.BAD), Cell.of(dash(k.label(), "")), Cell.of(dash(k.detail(), "")))).toList(), null));
        b.add(new Text(c.readyToClose() ? "All checks passed — this event is ready to close." : "Some checks are still open — see the items marked OPEN.",
                c.readyToClose() ? Tone.GOOD : Tone.WARN, false, false));
        b.add(Text.closing("Generated " + now.atZone(ZoneId.of("Africa/Johannesburg")).format(DATE_TIME) + " from live HandyFlow data. Contains no personal information about guests."));
        return new RecordDocument("Close-out pack " + event.getEventNumber(), BRAND, Head.titled("HandyFlow Events — Close-out pack", event.getTitle(), List.of(meta.toString())), b, "", true, Paper.A4);
    }

    private static Table table(double[] widths, String[] labels, boolean figures, List<List<Cell>> rows, List<Cell> total) {
        List<Column> columns = new ArrayList<>();
        for (int i = 0; i < labels.length; i++) columns.add(new Column(labels[i], widths[i], figures && i > 0));
        return new Table(columns, rows, total, null);
    }

    private static String money(BigDecimal v) { return v == null ? "R0.00" : String.format(Locale.ENGLISH, "R%,.2f", v); }
    private static String dash(String s) { return dash(s, "—"); }
    private static String dash(String s, String other) { return s != null ? s : other; }
}
