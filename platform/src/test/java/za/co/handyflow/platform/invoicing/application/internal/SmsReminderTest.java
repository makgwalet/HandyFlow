package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class SmsReminderTest {

    @Test void numbersBecomeE164() {
        assertEquals("+27821234567", SmsReminderRules.toE164("0821234567"));
        assertEquals("+27821234567", SmsReminderRules.toE164("082 123 4567"));
        assertEquals("+27821234567", SmsReminderRules.toE164("27821234567"));
        assertEquals("+27821234567", SmsReminderRules.toE164("+27 (82) 123-4567"));
        assertEquals("+27821234567", SmsReminderRules.toE164("0027821234567"));
        assertEquals("+27721234567", SmsReminderRules.toE164("072 123 4567"));
        assertEquals("+26771234567", SmsReminderRules.toE164("+267 71234567"));
    }

    @Test void landlinesAndJunkAreRefused() {
        assertNull(SmsReminderRules.toE164("011 123 4567"));
        assertNull(SmsReminderRules.toE164("012 345 6789"));
        assertNull(SmsReminderRules.toE164("082 123"));
        assertNull(SmsReminderRules.toE164("abc"));
        assertNull(SmsReminderRules.toE164(""));
        assertNull(SmsReminderRules.toE164(null));
        assertNull(SmsReminderRules.toE164("+2782123456789"));
    }

    @Test void messageFitsOneSms() {
        String m = SmsReminderRules.message("Acme Hardware", "INV-00012", new BigDecimal("1234.5"), 7);
        assertEquals("Acme Hardware: invoice INV-00012 is 7 days overdue, R1 234.50 owing. Please pay or contact us.", m);
        assertTrue(m.length() <= 160);
        assertTrue(SmsReminderRules.message("Acme", "INV-1", BigDecimal.TEN, 1).contains("1 day overdue"));
    }

    @Test void longNamesAreShortenedAndSymbolsDropped() {
        String m = SmsReminderRules.message("A".repeat(300) + " Pty Ltd", "ZETA-JHB-INV-00001", new BigDecimal("1000000.00"), 120);
        assertTrue(m.length() <= 160, "" + m.length());
        assertTrue(m.contains("ZETA-JHB-INV-00001"));
        assertTrue(m.contains("R1 000 000.00"));
        String acc = SmsReminderRules.message("Café Zoë ✓ “x”", "INV-1", BigDecimal.ONE, 3);
        assertTrue(acc.startsWith("Cafe Zoe x:"), acc);
        assertTrue(acc.chars().allMatch(c -> c < 128));
    }

    @Test void retries() {
        assertEquals("PENDING", SmsReminderRules.statusAfter(1));
        assertEquals("PENDING", SmsReminderRules.statusAfter(2));
        assertEquals("FAILED", SmsReminderRules.statusAfter(3));
        assertEquals(10, SmsReminderRules.delayMinutes(1));
        assertEquals(60, SmsReminderRules.delayMinutes(2));
    }

    @Test void wiring() throws Exception {
        String root = "src/main/java/za/co/handyflow/platform/invoicing/";
        String sched = Files.readString(Path.of(root + "application/internal/InvoicingScheduler.java"));
        assertTrue(sched.contains("smsReminders.queue"));
        assertTrue(sched.contains("smsReminders != null && mayEmail"), "an opted-out customer is not texted");
        String svc = Files.readString(Path.of(root + "application/internal/SmsReminderService.java"));
        assertTrue(svc.contains("if (!enabled(tenantId)) return false;"));
        assertTrue(svc.contains("FOR UPDATE SKIP LOCKED"));
        String ctl = Files.readString(Path.of(root + "api/SmsReminderController.java"));
        assertTrue(ctl.contains("SETTINGS_MANAGE"));
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1010__sms_reminders.sql"));
        assertTrue(mig.contains("enabled    BOOLEAN     NOT NULL DEFAULT FALSE"));
    }
}
