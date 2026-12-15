package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.bookingagency.domain.model.AgencyEmailText.Kind;
import za.co.handyflow.platform.bookingagency.domain.model.AgencyEmailText.Mail;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class AgencyEmailTextTest {

    private static final LocalDateTime START = LocalDateTime.of(2026, 12, 14, 10, 0);

    private Mail booking(Kind k, String customer, String phone) {
        return AgencyEmailText.booking(k, "Glow Salon", phone, customer, "Haircut", "Nomsa", START, "BK00012", "Sick", true);
    }

    @Test void confirmationSpeaksForTheClientBusinessNotTheAgency() {
        Mail m = booking(Kind.CONFIRMED, "Thandi Mokoena", "011 555 0000");
        assertEquals("Your booking at Glow Salon is confirmed", m.subject());
        assertTrue(m.text().startsWith("Hi Thandi,"));
        assertTrue(m.text().contains("Monday 14 December 2026 at 10:00"));
        assertTrue(m.text().contains("call 011 555 0000"));
        assertTrue(m.text().contains("attached file"));
    }

    @Test void withoutAPhoneItSaysReply() {
        assertTrue(booking(Kind.CONFIRMED, "Thandi", null).text().contains("reply to this email"));
    }

    @Test void cancellationGivesTheReasonAndNoCalendarHint() {
        Mail m = booking(Kind.CANCELLED, "Thandi", null);
        assertTrue(m.subject().contains("cancelled"));
        assertTrue(m.text().contains("Reason: Sick"));
        assertFalse(m.text().contains("attached file"));
    }

    @Test void rescheduleSaysMoved() {
        assertTrue(booking(Kind.RESCHEDULED, "Thandi", null).subject().contains("has moved"));
    }

    @Test void markupInANameIsEscaped() {
        Mail m = booking(Kind.CONFIRMED, "<script>x</script> Bob", null);
        assertFalse(m.html().contains("<script>"));
        assertTrue(m.html().contains("&lt;script&gt;"));
    }

    @Test void aMissingNameStillReadsWell() {
        assertTrue(booking(Kind.CONFIRMED, null, null).text().startsWith("Hi there,"));
    }

    @Test void invoiceEmailHasNumberAmountDueDateAndPaymentReference() {
        Mail m = AgencyEmailText.invoice("Bright Bookings", "hi@bright.co.za", "Glow Salon", "Lerato Dube", "INV-7", new BigDecimal("2875"),
                LocalDate.of(2026, 12, 8), true, "FNB, 62012345678");
        assertEquals("Invoice INV-7 from Bright Bookings", m.subject());
        assertTrue(m.text().startsWith("Hi Lerato,"));
        assertTrue(m.text().contains("due 8 December 2026"));
        assertTrue(m.text().contains("attached as a PDF"));
        assertTrue(m.text().contains("Use INV-7 as the payment reference"));
    }

    @Test void invoiceEmailWithoutAttachmentOrBankDoesNotClaimThem() {
        Mail m = AgencyEmailText.invoice("Bright", null, "Glow Salon", null, "INV-7", new BigDecimal("100"), LocalDate.of(2026, 12, 8), false, null);
        assertTrue(m.text().startsWith("Hi Glow Salon,"));
        assertFalse(m.text().contains("attached"));
        assertFalse(m.text().contains("Pay to"));
    }

    @Test void bookingReminderSpeaksForTheBusinessAndEscapes() {
        var m = AgencyEmailText.bookingReminder("Zed <b>Salon</b>", "011 555 0100", "Thandi Dube", "Cut & colour", "Nomsa",
                java.time.LocalDateTime.of(2026, 12, 15, 10, 30), "BK-0007");
        assertEquals("Reminder: your booking at Zed <b>Salon</b>, Tue 15 Dec at 10:30", m.subject());
        assertTrue(m.text().startsWith("Hi Thandi,"));
        assertTrue(m.text().contains("Tuesday 15 December 2026 at 10:30"));
        assertTrue(m.text().contains("please call 011 555 0100") || m.text().contains("Please call 011 555 0100"));
        assertTrue(m.html().contains("Zed &lt;b&gt;Salon&lt;/b&gt;"));
        assertTrue(m.html().contains("Cut &amp; colour"));
        assertFalse(m.html().contains("<b>Salon</b>"));
    }

    @Test void bookingReminderWithoutPhoneAsksForAReply() {
        var m = AgencyEmailText.bookingReminder("Zed", null, null, "Cut", null, java.time.LocalDateTime.of(2026, 12, 15, 10, 30), "BK-1");
        assertTrue(m.text().startsWith("Hi there,"));
        assertTrue(m.text().contains("reply to this email"));
        assertFalse(m.text().contains("With:"));
    }

    @Test void invoiceReminderGetsFirmerButStaysPolite() {
        var due = java.time.LocalDate.of(2026, 12, 1);
        var one = AgencyEmailText.invoiceReminder(1, "Agency", "a@x.co", "Zed", "Lerato M", "INV-9", new java.math.BigDecimal("1150.00"), due, 13, true, "FNB, account 123");
        var three = AgencyEmailText.invoiceReminder(3, "Agency", "a@x.co", "Zed", null, "INV-9", new java.math.BigDecimal("1150.00"), due, 13, false, null);
        assertTrue(one.subject().startsWith("Reminder: invoice INV-9"));
        assertTrue(three.subject().startsWith("Final reminder: invoice INV-9"));
        assertTrue(one.text().startsWith("Hi Lerato,"));
        assertTrue(three.text().startsWith("Hi Zed,"));
        assertTrue(one.text().contains("13 days ago"));
        assertTrue(one.text().contains("attached again"));
        assertFalse(three.text().contains("attached again"));
        assertTrue(one.text().contains("Pay to: FNB, account 123"));
        assertFalse(three.text().contains("Pay to"));
        assertTrue(three.text().contains("already paid"));
    }

    @Test void invoiceReminderSingularDayAndNotYetOverdue() {
        var m = AgencyEmailText.invoiceReminder(2, "Agency", null, "Zed", "Lerato", "INV-9", new java.math.BigDecimal("10"), java.time.LocalDate.of(2026, 12, 13), 1, false, null);
        assertTrue(m.text().contains("1 day ago"));
        assertFalse(m.text().contains("1 days"));
        assertTrue(m.subject().startsWith("Second reminder"));
        var n = AgencyEmailText.invoiceReminder(1, "Agency", null, "Zed", "Lerato", "INV-9", new java.math.BigDecimal("10"), java.time.LocalDate.of(2026, 12, 20), 0, false, null);
        assertFalse(n.text().contains("ago"));
    }

    @Test void statementEmailSaysHowMuchIsOwedAndHowManyAreLate() {
        var m = AgencyEmailText.statement("Agency", "a@x.co", "Zed Salon", "Lerato M", new java.math.BigDecimal("2300.00"), java.time.LocalDate.of(2026, 12, 14), 2, true, "FNB 123");
        assertEquals("Statement from Agency as at 14 December 2026", m.subject());
        assertTrue(m.text().startsWith("Hi Lerato,"));
        assertTrue(m.text().contains("2 invoices are past the due date"));
        assertTrue(m.text().contains("attached as a PDF"));
        assertTrue(m.text().contains("Pay to: FNB 123"));
        assertTrue(m.text().contains("already paid"));
    }

    @Test void statementEmailSingularAndWithoutExtras() {
        var m = AgencyEmailText.statement("Agency <b>", null, "Zed", null, new java.math.BigDecimal("10"), java.time.LocalDate.of(2026, 12, 14), 1, false, null);
        assertTrue(m.text().startsWith("Hi Zed,"));
        assertTrue(m.text().contains("1 invoice is past"));
        assertFalse(m.text().contains("attached"));
        assertFalse(m.text().contains("Pay to"));
        assertTrue(m.html().contains("Agency &lt;b&gt;"));
        var none = AgencyEmailText.statement("Agency", null, "Zed", null, new java.math.BigDecimal("10"), java.time.LocalDate.of(2026, 12, 14), 0, false, null);
        assertFalse(none.text().contains("past the due date"));
    }

    @Test void approvalRequestAsksTheClientAndTellsNoSecrets() {
        var m = AgencyEmailText.approvalRequest("Agency <b>", "Glow", "Lerato Dube", "Sipho", "Haircut", START, "BK00012");
        assertTrue(m.subject().contains("waiting for your approval"));
        assertTrue(m.text().startsWith("Hi Lerato,"));
        assertTrue(m.text().contains("Sipho"));
        assertTrue(m.text().contains("BK00012"));
        assertTrue(m.text().contains("approve or decline"));
        assertTrue(m.html().contains("Agency &lt;b&gt;"));
        var anon = AgencyEmailText.approvalRequest("Agency", "Glow", null, null, "Haircut", START, "BK1");
        assertTrue(anon.text().startsWith("Hi Glow,"));
        assertTrue(anon.text().contains("a customer"));
    }

    @Test void creditNoteEmailNamesTheNoteAndInvoice() {
        var m = AgencyEmailText.creditNote("Agency <b>", "a@x.co.za", "Glow", "Lerato Dube", "BAC00002", "BA00007", new BigDecimal("115.00"), true);
        assertTrue(m.subject().contains("BAC00002"));
        assertTrue(m.text().startsWith("Hi Lerato,"));
        assertTrue(m.text().contains("BA00007"));
        assertTrue(m.text().contains("attached"));
        assertTrue(m.html().contains("Agency &lt;b&gt;"));
        var none = AgencyEmailText.creditNote("Agency", null, "Glow", null, "BAC1", "BA1", BigDecimal.TEN, false);
        assertFalse(none.text().contains("attached"));
        assertTrue(none.text().startsWith("Hi Glow,"));
    }

    @Test void changeRequestEmailTellsTheAgencyNothingHasChanged() {
        var c = AgencyEmailText.changeRequest("Glow", "Sipho", "Haircut", START, "BK00012", false, "Friday afternoon", "Portal: lerato@glow.co.za");
        assertTrue(c.subject().contains("asked to move"));
        assertTrue(c.text().contains("Portal: lerato@glow.co.za (Glow) asked to move the booking for Sipho."));
        assertTrue(c.text().contains("They would like: Friday afternoon"));
        assertTrue(c.text().contains("Nothing has changed yet"));
        var x = AgencyEmailText.changeRequest("Glow <i>", null, "Haircut", START, "BK1", true, null, null);
        assertTrue(x.subject().contains("asked to cancel"));
        assertFalse(x.text().contains("Message:"));
        assertTrue(x.html().contains("Glow &lt;i&gt;"));
    }

    @Test void approvalNudgeSaysItIsAReminderAndKeepsTheDetails() {
        var m = AgencyEmailText.approvalNudge("Agency", "Glow", "Lerato Dube", "Sipho", "Haircut", START, "BK00012");
        assertTrue(m.subject().startsWith("Reminder:"));
        assertTrue(m.text().contains("Hi Lerato,"));
        assertTrue(m.text().contains("still waiting for you"));
        assertTrue(m.text().contains("BK00012"));
        assertTrue(m.html().contains("still waiting for you"));
    }

    @Test void rulebookRequestNamesTheClientAndVersionAndEscapesText() {
        var m = AgencyEmailText.rulebookRequest("Desk Co", "Glow <b>Salon", "Thandi Mokoena", 3);
        assertTrue(m.subject().contains("Glow <b>Salon"));
        assertTrue(m.text().startsWith("Hi Thandi,"));
        assertTrue(m.text().contains("version 3"));
        assertTrue(!m.html().contains("Glow <b>Salon") && m.html().contains("Glow &lt;b&gt;Salon"));
    }

    @Test void rulebookDecisionSaysApprovedOrChangesAskedWithTheComment() {
        var yes = AgencyEmailText.rulebookDecision("Glow", 2, true, "thandi@glow.co.za", null);
        assertEquals("Glow approved rulebook version 2", yes.subject());
        assertTrue(yes.text().contains("thandi@glow.co.za"));
        var no = AgencyEmailText.rulebookDecision("Glow", 2, false, "thandi@glow.co.za", "Please add our Saturday hours <now>");
        assertTrue(no.subject().contains("asked for changes"));
        assertTrue(no.html().contains("&lt;now&gt;") && !no.html().contains("<now>"));
    }

    private static final String LINK = "https://app.example.co.za/booking/AbCdEfGhIjKlMnOpQrStUvWxYz012345";

    @Test void confirmationAndMoveCarryTheCustomersLinkAndKeepThePhoneAsBackup() {
        for (Kind k : new Kind[]{Kind.CONFIRMED, Kind.RESCHEDULED}) {
            Mail m = AgencyEmailText.booking(k, "Glow Salon", "011 555 0000", "Thandi", "Haircut", "Nomsa", START, "BK00012", null, true, LINK);
            assertTrue(m.text().contains("To move or cancel your booking, open this link:\n" + LINK), k.name());
            assertTrue(m.text().contains("Or call 011 555 0000."));
            assertTrue(m.html().contains("<a href=\"" + LINK + "\">Manage your booking</a>"));
            assertFalse(m.text().contains("To change or cancel, call"));
        }
    }

    @Test void aCancelledBookingGetsNoLinkEvenIfOneIsGiven() {
        Mail m = AgencyEmailText.booking(Kind.CANCELLED, "Glow Salon", "011 555 0000", "Thandi", "Haircut", "Nomsa", START, "BK00012", "Sick", true, LINK);
        assertFalse(m.text().contains(LINK));
        assertFalse(m.html().contains(LINK));
    }

    @Test void withoutALinkTheEmailsAreExactlyAsBefore() {
        Mail old = booking(Kind.CONFIRMED, "Thandi", "011 555 0000");
        Mail none = AgencyEmailText.booking(Kind.CONFIRMED, "Glow Salon", "011 555 0000", "Thandi", "Haircut", "Nomsa", START, "BK00012", "Sick", true, null);
        assertTrue(old.text().equals(none.text()) && old.html().equals(none.html()));
        Mail r1 = AgencyEmailText.bookingReminder("Glow Salon", "011 555 0000", "Thandi", "Haircut", "Nomsa", START, "BK00012");
        Mail r2 = AgencyEmailText.bookingReminder("Glow Salon", "011 555 0000", "Thandi", "Haircut", "Nomsa", START, "BK00012", null);
        assertTrue(r1.text().equals(r2.text()) && r1.html().equals(r2.html()));
        assertTrue(r1.text().contains("Need to change or cancel? Please call 011 555 0000."));
    }

    @Test void theReminderCarriesTheLink() {
        Mail m = AgencyEmailText.bookingReminder("Glow Salon", null, "Thandi", "Haircut", "Nomsa", START, "BK00012", LINK);
        assertTrue(m.text().contains("Need to move or cancel? Open this link:\n" + LINK));
        assertFalse(m.text().contains("Or call"));
        assertTrue(m.html().contains("Manage your booking"));
    }

    @Test void theLinkIsEscapedInTheHtml() {
        Mail m = AgencyEmailText.bookingReminder("Glow Salon", null, "Thandi", "Haircut", null, START, "BK00012", "https://x.example/a?b=1&c=\"2\"");
        assertTrue(m.html().contains("b=1&amp;c=&quot;2&quot;") && !m.html().contains("c=\"2\""));
    }

    @Test void theClientIsToldWhenACustomerCancelsOrMoves() {
        LocalDateTime was = START.minusDays(2);
        Mail c = AgencyEmailText.customerChange("Call Desk", "Glow Salon", "Lerato Dube", "Thandi Mokoena", "Haircut", START, "BK00012", true, null, "Sick");
        assertTrue(c.subject().startsWith("Thandi Mokoena cancelled a booking"));
        assertTrue(c.text().startsWith("Hi Lerato,"));
        assertTrue(c.text().contains("Was: Monday 14 December 2026 at 10:00") && c.text().contains("Reason: Sick"));
        Mail m = AgencyEmailText.customerChange("Call Desk", "Glow Salon", "Lerato Dube", "Thandi Mokoena", "Haircut", START, "BK00012", false, was, null);
        assertTrue(m.subject().startsWith("Thandi Mokoena moved a booking"));
        assertTrue(m.text().contains("Now: Monday 14 December 2026 at 10:00") && m.text().contains("Was: Saturday 12 December 2026 at 10:00"));
        assertFalse(m.text().contains("Reason:"));
    }

    @Test void theChangeNoticeEscapesCustomerText() {
        Mail c = AgencyEmailText.customerChange("Call Desk", "Glow", null, "<b>Eve</b>", "Cut", START, "BK1", true, null, "<script>x</script>");
        assertFalse(c.html().contains("<script>") || c.html().contains("<b>Eve"));
        assertTrue(c.text().startsWith("Hi there,"));
    }
}
