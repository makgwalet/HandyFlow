package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks that the overdue sweep follows the company's reminder settings. Run from the platform folder. */
class ReminderWiringTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/invoicing");

    private static String read(String relative) throws IOException { return Files.readString(MAIN.resolve(relative)); }

    @Test void theSweepUsesTheCompanysLadderLabelsAndSendWindow() throws IOException {
        String s = read("application/internal/InvoicingScheduler.java");
        assertTrue(s.contains("invoice.nextOverdueReminderThreshold(daysOverdue, settings.ladderArray())"));
        assertFalse(s.contains("OVERDUE_ESCALATION_THRESHOLDS"), "the fixed ladder is gone");
        assertFalse(s.contains("urgencyLabelFor"), "the fixed day-to-label table is gone");
        assertTrue(s.contains("ReminderRules.label("));
        assertTrue(s.contains(".notBefore(\n"), "the email is held until business hours");
        assertTrue(s.contains("BusinessCalendar.zoneOf(calendar, tenantId)"), "in the company's own zone");
    }

    @Test void aCustomerWhoIsNotChasedGetsNoEmailButStaffAreStillAlerted() throws IOException {
        String s = read("application/internal/InvoicingScheduler.java");
        assertTrue(s.contains("boolean mayEmail = settings.enabled() && !(reminderSettings != null && reminderSettings.optedOut(tenantId, invoice.getCustomerId()))"));
        int mail = s.indexOf("if (!mayEmail)");
        int staff = s.indexOf("staffNotifier.notify(invoice.getTenantId(), NotificationType.INVOICE_OVERDUE");
        assertTrue(mail > 0 && staff > mail, "the alert is outside the email check");
        assertTrue(s.indexOf("recordOverdueReminderSent(threshold") > staff, "the step is still recorded, so a resumed customer is not sent the backlog");
    }

    @Test void theReminderSettingsAreInjectedWithoutChangingTheSchedulersConstructor() throws IOException {
        String s = read("application/internal/InvoicingScheduler.java");
        int field = s.indexOf("private ReminderSettingsService reminderSettings;");
        assertTrue(field > 0);
        assertTrue(s.lastIndexOf("@org.springframework.beans.factory.annotation.Autowired(required = false)", field) > field - 200);
    }

    @Test void theEndpointsAreGuarded() throws IOException {
        String c = read("api/ReminderSettingsController.java");
        assertTrue(c.indexOf("hasAuthority('SETTINGS_MANAGE')") > c.indexOf("@PutMapping(\"/reminder-settings\")"));
        assertTrue(c.indexOf("hasAuthority('INVOICE_SEND')") > c.indexOf("@PutMapping(\"/customers/{customerId}/reminders\")"));
    }

    @Test void aBadSettingIsRefusedBeforeItIsSaved() throws IOException {
        String s = read("application/internal/ReminderSettingsService.java");
        assertTrue(s.indexOf("ReminderRules.settingsProblem(") < s.indexOf("INSERT INTO inv_reminder_settings"));
        assertTrue(s.contains("ReminderRules.DEFAULT_LADDER"), "a damaged stored ladder falls back to the default");
    }
}
