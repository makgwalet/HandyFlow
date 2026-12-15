package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BookingEmailTextTest {

    private static final BookingEmailText.Business BIZ = new BookingEmailText.Business("Glow Salon", "011 555 0100", "hello@glow.co.za", "1 Main Rd, Sandton");
    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 15, 9, 0);
    private static BookingEmailText.Facts facts(String customer, BigDecimal price) {
        return new BookingEmailText.Facts(customer, "Haircut", "Nomsa", START, START.plusHours(1), "BK-2026-00043", price);
    }

    @Test void confirmedSpeaksForTheBusinessNotForHandyFlow() {
        var m = BookingEmailText.build(BookingEmailText.Kind.CONFIRMED, BIZ, facts("Thandi Mokoena", new BigDecimal("350.00")), null, true, null);
        assertTrue(m.subject().contains("Glow Salon"));
        assertTrue(m.text().contains("Hi Thandi,"));
        assertTrue(m.text().contains("Tuesday 15 December 2026, 09:00 to 10:00"));
        assertTrue(m.text().contains("With: Nomsa"));
        assertTrue(m.text().contains("BK-2026-00043"));
        assertTrue(m.text().contains("011 555 0100"));
        assertTrue(m.text().contains("1 Main Rd"));
        assertTrue(m.text().contains("calendar file"));
        assertFalse(m.html().contains("Business Operating System"));
        assertTrue(m.text().contains("R"));
    }
    @Test void receivedSaysWeWillConfirm() {
        var m = BookingEmailText.build(BookingEmailText.Kind.RECEIVED, BIZ, facts("Thandi", null), null, false, null);
        assertTrue(m.text().contains("will confirm"));
        assertFalse(m.text().contains("calendar file"));
        assertFalse(m.text().contains("Price:"));
    }
    @Test void rescheduledShowsWhereItWas() {
        var m = BookingEmailText.build(BookingEmailText.Kind.RESCHEDULED, BIZ, facts("Thandi", null), null, true, "Monday 14 December 2026, 08:00 to 09:00");
        assertTrue(m.subject().contains("moved"));
        assertTrue(m.text().contains("Was: Monday 14 December 2026"));
        assertTrue(m.text().contains("When: Tuesday 15 December 2026"));
    }
    @Test void cancelledShowsReasonAndNoPrice() {
        var m = BookingEmailText.build(BookingEmailText.Kind.CANCELLED, BIZ, facts("Thandi", new BigDecimal("350")), "Staff sick", true, null);
        assertTrue(m.subject().contains("cancelled"));
        assertTrue(m.text().contains("Reason: Staff sick"));
        assertFalse(m.text().contains("Price:"));
        assertTrue(m.text().contains("removes it from your calendar"));
    }
    @Test void reminderNamesTheService() {
        var m = BookingEmailText.build(BookingEmailText.Kind.REMINDER, BIZ, facts("Thandi", null), null, false, null);
        assertTrue(m.subject().startsWith("Reminder:"));
        assertTrue(m.text().contains("What: Haircut"));
    }
    @Test void everythingFromAPersonIsEscaped() {
        var biz = new BookingEmailText.Business("Glow <i>Salon</i>", null, null, null);
        var m = BookingEmailText.build(BookingEmailText.Kind.CONFIRMED, biz, new BookingEmailText.Facts("<b>Eve</b>", "Cut & <u>style</u>", null, START, START.plusHours(1), "BK1", null), null, false, null);
        assertFalse(m.html().contains("<b>Eve</b>"));
        assertTrue(m.html().contains("&lt;b&gt;Eve&lt;/b&gt;") || m.html().contains("Hi &lt;b&gt;Eve"));
        assertTrue(m.html().contains("Cut &amp; &lt;u&gt;style&lt;/u&gt;"));
        assertTrue(m.html().contains("Glow &lt;i&gt;Salon&lt;/i&gt;"));
    }
    @Test void aMissingBusinessNameAndCustomerNameStillReadWell() {
        var m = BookingEmailText.build(BookingEmailText.Kind.CONFIRMED, new BookingEmailText.Business(null, null, null, null), facts(null, null), null, false, null);
        assertTrue(m.text().startsWith("Hi there,"));
        assertTrue(m.subject().contains("at us"));
    }
    @Test void midnightEndShowsAs24() {
        assertTrue(BookingEmailText.when(LocalDateTime.of(2026, 12, 15, 22, 0), LocalDateTime.of(2026, 12, 16, 0, 0)).endsWith("22:00 to 24:00"));
    }

    @Test void brandColourIsUsedOnlyWhenItIsPlainHex() {
        assertEquals("#0D9488", BookingEmailText.safeAccent("#0D9488"));
        assertEquals(BookingEmailText.DEFAULT_ACCENT, BookingEmailText.safeAccent(null));
        assertEquals(BookingEmailText.DEFAULT_ACCENT, BookingEmailText.safeAccent("red; background:url(x)"));
        assertEquals(BookingEmailText.DEFAULT_ACCENT, BookingEmailText.safeAccent("#12345"));
    }
    @Test void emailCarriesTheBrandColour() {
        var biz = new BookingEmailText.Business("Glow Salon", null, null, null);
        var f = new BookingEmailText.Facts("Thandi Dlamini", "Haircut", null, java.time.LocalDateTime.of(2026, 12, 15, 9, 0), java.time.LocalDateTime.of(2026, 12, 15, 10, 0), "BK-1", null);
        var mail = BookingEmailText.build(BookingEmailText.Kind.CONFIRMED, biz, f, null, false, null, "https://x.test/booking/abc", "#0D9488");
        assertTrue(mail.html().contains("background:#0D9488"));
        assertTrue(mail.html().contains("color:#0D9488"));
        assertFalse(mail.text().contains("#0D9488"));
        var plain = BookingEmailText.build(BookingEmailText.Kind.CONFIRMED, biz, f, null, false, null, null, "evil");
        assertTrue(plain.html().contains(BookingEmailText.DEFAULT_ACCENT));
        assertFalse(plain.html().contains("evil"));
    }

    @Test void noShowNoticeIsKindAndHasNoCalendarLinkOrPrice() {
        var biz = new BookingEmailText.Business("Glow Salon", "011 555 0100", null, null);
        var f = new BookingEmailText.Facts("Thandi Dlamini", "Haircut", "Nomsa", java.time.LocalDateTime.of(2026, 12, 15, 9, 0), java.time.LocalDateTime.of(2026, 12, 15, 10, 0), "BK-1", new BigDecimal("350.00"));
        var mail = BookingEmailText.build(BookingEmailText.Kind.NO_SHOW, biz, f, null, false, null, "https://x.test/booking/abc", null);
        assertTrue(mail.subject().startsWith("We missed you at Glow Salon"));
        assertTrue(mail.text().contains("Was: Tuesday 15 December 2026, 09:00 to 10:00"));
        assertTrue(mail.text().contains("To book again"));
        assertFalse(mail.text().contains("Price"));
        assertFalse(mail.text().contains("x.test/booking"));
        assertFalse(mail.text().toLowerCase().contains("fee"));
    }
}
