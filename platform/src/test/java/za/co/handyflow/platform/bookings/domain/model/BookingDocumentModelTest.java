package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookingDocumentModelTest {

    private static final BookingDocumentModel.Business BIZ = BookingDocumentModel.Business.of("Glow Salon", "1 Main Rd, Sandton", "011 555 0100", "hello@glow.co.za");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 9, 0);
    private static final LocalDate DAY = LocalDate.of(2026, 12, 15);

    private static BookingDocumentModel.ConfirmationFacts facts(String status, BigDecimal price, String notes) {
        return new BookingDocumentModel.ConfirmationFacts(status, "BK-2026-00043", "Thandi Mokoena", "Haircut", "Nomsa", DAY, LocalTime.of(9, 0), LocalTime.of(10, 0), price, notes);
    }
    private static String value(BookingDocumentModel.Confirmation c, String label) {
        return c.rows().stream().filter(r -> r.label().equals(label)).map(BookingDocumentModel.Row::value).findFirst().orElse(null);
    }

    @Test void businessLinesAreAddressThenContact() {
        assertEquals("Glow Salon", BIZ.name());
        assertEquals("1 Main Rd, Sandton", BIZ.lines().get(0));
        assertEquals("Phone 011 555 0100  ·  hello@glow.co.za", BIZ.lines().get(1));
        assertTrue(BIZ.footer().startsWith("Glow Salon  ·  1 Main Rd"));
    }
    @Test void aBusinessWithNoDetailsStillPrints() {
        var b = BookingDocumentModel.Business.of(null, null, null, null);
        assertEquals("Your appointment", b.name());
        assertTrue(b.lines().isEmpty());
        assertEquals("Your appointment", b.footer());
    }
    @Test void confirmationShowsTheFactsInOrder() {
        var c = BookingDocumentModel.confirmation(BIZ, facts("CONFIRMED", new BigDecimal("350.00"), "Bring a photo"), NOW);
        assertEquals("Your appointment is confirmed", c.statusLine());
        assertEquals("Tuesday 15 December 2026", value(c, "Date"));
        assertEquals("09:00 to 10:00", value(c, "Time"));
        assertEquals("Nomsa", value(c, "With"));
        assertEquals("Bring a photo", value(c, "Notes"));
        assertTrue(value(c, "Price").contains("350"));
        assertEquals("Reference", c.rows().get(0).label());
        assertTrue(c.hasInstructions());
        assertEquals("Issued 14 Dec 2026 at 09:00", c.issuedText());
    }
    @Test void confirmationLeavesOutWhatIsMissing() {
        var c = BookingDocumentModel.confirmation(BIZ, new BookingDocumentModel.ConfirmationFacts("CONFIRMED", "BK1", null, "Cut", null, DAY, LocalTime.of(22, 0), LocalTime.MIDNIGHT, BigDecimal.ZERO, " "), NOW);
        assertNull(value(c, "With"));
        assertNull(value(c, "Price"));
        assertNull(value(c, "Notes"));
        assertNull(value(c, "Booked for"));
        assertEquals("22:00 to 24:00", value(c, "Time"));
    }
    @Test void waitingAndCancelledBookingsSayWhatTheyAre() {
        assertTrue(BookingDocumentModel.confirmation(BIZ, facts("PENDING", null, null), NOW).statusLine().contains("waiting to be confirmed"));
        var cancelled = BookingDocumentModel.confirmation(BIZ, facts("CANCELLED", null, null), NOW);
        assertTrue(cancelled.statusLine().contains("cancelled"));
        assertFalse(cancelled.hasInstructions());
    }
    @Test void daySheetListsEachBookingWithFriendlyStatus() {
        var sheet = BookingDocumentModel.daySheet(BIZ, DAY, "All staff", List.of(
                new BookingDocumentModel.SheetFacts(LocalTime.of(9, 0), LocalTime.of(10, 0), "Thandi", "082 555 0101", "Haircut", "Nomsa", "CONFIRMED", null),
                new BookingDocumentModel.SheetFacts(LocalTime.of(10, 30), LocalTime.of(11, 0), null, null, "Trim", null, "PENDING", "First visit")), NOW);
        assertEquals("Tuesday 15 December 2026", sheet.dateText());
        assertEquals("2 bookings", sheet.summary());
        assertEquals("Confirmed", sheet.rows().get(0).status());
        assertEquals("Walk-in", sheet.rows().get(1).customer());
        assertEquals("Not assigned", sheet.rows().get(1).staff());
        assertEquals("Waiting", sheet.rows().get(1).status());
        assertTrue(sheet.rows().get(1).hasNotes());
        assertFalse(sheet.rows().get(0).hasNotes());
        assertFalse(sheet.isEmpty());
    }
    @Test void anEmptyDaySaysSo() {
        var sheet = BookingDocumentModel.daySheet(BIZ, DAY, "Nomsa", List.of(), NOW);
        assertTrue(sheet.isEmpty());
        assertEquals("Nothing booked.", sheet.summary());
        assertEquals("1 booking", BookingDocumentModel.daySheet(BIZ, DAY, "x", List.of(new BookingDocumentModel.SheetFacts(LocalTime.of(9, 0), null, "A", null, null, null, "DONE", null)), NOW).summary());
    }
    @Test void theRoomColumnShowsOnlyWhenSomeBookingIsInARoom() {
        var none = BookingDocumentModel.daySheet(BIZ, DAY, "All staff", List.of(
                new BookingDocumentModel.SheetFacts(LocalTime.of(9, 0), LocalTime.of(10, 0), "A", null, "Cut", "Nomsa", "CONFIRMED", null)), NOW);
        assertFalse(none.showRooms());
        var some = BookingDocumentModel.daySheet(BIZ, DAY, "All staff", List.of(
                new BookingDocumentModel.SheetFacts(LocalTime.of(9, 0), LocalTime.of(10, 0), "A", null, "Cut", "Nomsa", "CONFIRMED", null, "Chair 1"),
                new BookingDocumentModel.SheetFacts(LocalTime.of(10, 0), LocalTime.of(11, 0), "B", null, "Cut", "Nomsa", "CONFIRMED", null)), NOW);
        assertTrue(some.showRooms());
        assertEquals("Chair 1", some.rows().get(0).room());
        assertEquals("", some.rows().get(1).room());
    }
}
