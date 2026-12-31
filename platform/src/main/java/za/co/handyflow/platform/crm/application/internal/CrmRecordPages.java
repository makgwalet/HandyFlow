package za.co.handyflow.platform.crm.application.internal;

import za.co.handyflow.platform.crm.domain.model.Customer;
import za.co.handyflow.platform.crm.domain.model.CustomerActivity;
import za.co.handyflow.platform.shared.document.DocumentBranding;
import za.co.handyflow.platform.shared.document.DocumentParts.Row;
import za.co.handyflow.platform.shared.document.RecordDocument;
import za.co.handyflow.platform.shared.document.RecordDocument.*;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * What the customer profile and the personal-information export say, for the shared template. Every word is the word of the earlier papers;
 * the export answers a legal request, so a change of wording needs the owner's approval. Pure: no repository, no clock, no PDF library.
 */
final class CrmRecordPages {

    private CrmRecordPages() {}

    private static final ZoneId SAST = ZoneId.of("Africa/Johannesburg");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH).withZone(SAST);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.ENGLISH).withZone(SAST);
    private static final DocumentBranding BRAND = DocumentBranding.of("HandyFlow CRM", "NAVY", null, null, false);

    static RecordDocument profile(Customer c, List<CustomerActivity> activities, Instant now) {
        List<Block> b = new ArrayList<>();
        b.add(new Section(2, "Customer Information"));
        List<Row> rows = new ArrayList<>(identity(c));
        rows.add(new Row("Added", day(c.getCreatedAt())));
        if (c.getAddress() != null && !c.getAddress().isEmpty()) rows.add(new Row("Address", address(c.getAddress())));
        b.add(new Pairs(rows, true, false));
        if (c.getTags() != null && !c.getTags().isEmpty()) {
            b.add(new Section(2, "Tags"));
            b.add(Text.of(String.join("  ", c.getTags())));
        }
        if (c.getNotes() != null && !c.getNotes().isBlank()) {
            b.add(new Section(2, "Notes"));
            b.add(Text.of(c.getNotes()));
        }
        if (!activities.isEmpty()) {
            b.add(new Section(2, "Activity Timeline (last " + activities.size() + " entries)"));
            b.add(new Table(List.of(new Column("Date", 20, false), new Column("Event", 32, false), new Column("Note / Detail", 48, false)),
                    activities.stream().map(a -> List.of(Cell.of(time(a.getCreatedAt())), Cell.of(profileLabel(a.getActivityType().name())), Cell.of(a.getNote() != null ? a.getNote() : ""))).toList(), null, null));
        }
        b.add(Text.closing("Generated " + TIME.format(now) + " · HandyFlow CRM · Confidential"));
        return new RecordDocument("Customer Profile", BRAND, Head.banded("Customer Profile", List.of("HandyFlow CRM")), b, "", true, Paper.A4);
    }

    static RecordDocument popiaExport(Customer c, List<CustomerActivity> activities, String requestedBy, Instant now) {
        List<Block> b = new ArrayList<>();
        b.add(new Section(2, "Export Details"));
        b.add(new Pairs(List.of(new Row("Generated", TIME.format(now)), new Row("Requested by", requestedBy), new Row("Processing history entries", String.valueOf(activities.size()))), true, false));
        b.add(new Section(2, "Personal Information Held"));
        List<Row> rows = new ArrayList<>(identity(c));
        if (c.getAddress() != null && !c.getAddress().isEmpty()) rows.add(new Row("Address", address(c.getAddress())));
        rows.add(new Row("Tags", c.getTags() == null || c.getTags().isEmpty() ? "—" : String.join(", ", c.getTags())));
        rows.add(new Row("Notes", dash(c.getNotes())));
        rows.add(new Row("Record created", day(c.getCreatedAt())));
        rows.add(new Row("Record updated", day(c.getUpdatedAt())));
        if (c.getDeletedAt() != null) rows.add(new Row("Record deleted", day(c.getDeletedAt())));
        b.add(new Pairs(rows, true, false));
        b.add(new Section(2, "Complete Processing History (" + activities.size() + " entries)"));
        if (activities.isEmpty()) {
            b.add(new Text("No processing history recorded.", Tone.MUTED, false, false));
        } else {
            b.add(new Table(List.of(new Column("Date", 20, false), new Column("Event", 30, false), new Column("Detail", 50, false)),
                    activities.stream().map(a -> List.of(Cell.of(time(a.getCreatedAt())), Cell.of(exportLabel(a.getActivityType().name())), Cell.of(detail(a)))).toList(), null, null));
        }
        b.add(Text.closing("This export was generated under POPIA Section 23 in response to a data subject access request. It includes all personal information held "
                + "and the complete processing history for this record. Generated " + TIME.format(now) + " · HandyFlow CRM · Confidential"));
        return new RecordDocument("POPIA Data Subject Export", BRAND,
                Head.banded("POPIA Data Subject Export", List.of("Protection of Personal Information Act — Section 23 request")), b, "", true, Paper.A4);
    }

    private static List<Row> identity(Customer c) {
        return List.of(new Row("Name", dash(c.getName())), new Row("Type", c.getCustomerType().name()), new Row("Status", c.getStatus().name()),
                new Row("Email", dash(c.getEmail())), new Row("Phone", dash(c.getPhone())), new Row("VAT Number", dash(c.getTaxNumber())));
    }

    private static String detail(CustomerActivity a) {
        if (a.getNote() != null && !a.getNote().isBlank()) return a.getNote();
        if (a.getPayload() == null || a.getPayload().isEmpty()) return "";
        return a.getPayload().entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).reduce((x, y) -> x + "; " + y).orElse("");
    }

    private static String address(Map<String, String> a) {
        return String.join(", ", a.getOrDefault("street", ""), a.getOrDefault("suburb", ""), a.getOrDefault("city", ""), a.getOrDefault("province", ""), a.getOrDefault("postalCode", ""))
                .replaceAll("(, )+", ", ").replaceAll("^, |, $", "");
    }

    /** The profile names fewer events than the export does, as before; the rest print their code. */
    private static String profileLabel(String type) {
        return switch (type) {
            case "MARKETING_OPTED_IN", "MARKETING_OPTED_OUT", "RETENTION_REVIEW_REQUIRED", "QUOTE_LINKED" -> type;
            default -> exportLabel(type);
        };
    }

    private static String exportLabel(String type) {
        return switch (type) {
            case "CREATED" -> "Customer created";
            case "UPDATED" -> "Details updated";
            case "DELETED" -> "Customer deleted";
            case "RESTORED" -> "Customer restored";
            case "STATUS_CHANGED" -> "Status changed";
            case "TAG_ADDED" -> "Tag added";
            case "TAG_REMOVED" -> "Tag removed";
            case "NOTE_ADDED" -> "Note added";
            case "BOOKING_LINKED" -> "Booking linked";
            case "INVOICE_LINKED" -> "Invoice linked";
            case "QUOTE_LINKED" -> "Quote linked";
            case "MARKETING_OPTED_IN" -> "Marketing opt-in";
            case "MARKETING_OPTED_OUT" -> "Marketing opt-out";
            case "RETENTION_REVIEW_REQUIRED" -> "Retention review required";
            default -> type;
        };
    }

    private static String dash(String s) { return s != null ? s : "—"; }
    private static String day(Instant i) { return i != null ? DATE.format(i) : "—"; }
    private static String time(Instant i) { return i != null ? TIME.format(i) : "—"; }
}
