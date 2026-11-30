package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.domain.model.RecurringEscalationRules;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class RecurringEscalationTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static LocalDate day(String s) { return LocalDate.parse(s); }
    private static String read(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/" + rel)); }

    @Test void theIncreaseIsDueOnTheFirstRunOnOrAfterItsDate() {
        assertFalse(RecurringEscalationRules.due(day("2027-03-01"), day("2027-02-28")));
        assertTrue(RecurringEscalationRules.due(day("2027-03-01"), day("2027-03-01")));
        assertTrue(RecurringEscalationRules.due(day("2027-03-01"), day("2027-03-15")), "a run a little later still applies it");
        assertFalse(RecurringEscalationRules.due(null, day("2027-03-15")));
    }

    @Test void pricesAreRaisedToTheCent() {
        assertEquals(d("4400.00"), RecurringEscalationRules.raise(d("4000.00"), d("10")));
        assertEquals(d("4280.00"), RecurringEscalationRules.raise(d("4000.00"), d("7")));
        assertEquals(d("100.53"), RecurringEscalationRules.raise(d("99.99"), d("0.54")));
        assertEquals(d("0.00"), RecurringEscalationRules.raise(d("0.00"), d("9")));
        assertEquals(d("123.46"), RecurringEscalationRules.raise(d("123.455"), d("0")), "unchanged price is still held to two decimals");
    }

    @Test void theNextIncreaseIsAYearOnAndInTheFuture() {
        assertEquals(day("2028-03-01"), RecurringEscalationRules.nextAfter(day("2027-03-01"), day("2027-03-01")));
        assertEquals(day("2028-03-01"), RecurringEscalationRules.nextAfter(day("2027-03-01"), day("2027-03-20")));
        assertEquals(day("2029-03-01"), RecurringEscalationRules.nextAfter(day("2027-03-01"), day("2028-03-01")), "a schedule paused for a year skips the missed one");
        assertEquals(day("2028-02-29"), RecurringEscalationRules.nextAfter(day("2024-02-29"), day("2027-03-05")), "29 February comes back in leap years");
    }

    @Test void setsAndClearsOnlyWhenItMakesSense() {
        LocalDate today = day("2026-11-30");
        assertNull(RecurringEscalationRules.problem(d("7"), day("2027-03-01"), today, false, "ACTIVE"));
        assertNull(RecurringEscalationRules.problem(d("7.5"), day("2027-03-01"), today, false, "PAUSED"));
        assertNull(RecurringEscalationRules.problem(null, null, today, false, "ACTIVE"), "both empty clears it");
        assertNull(RecurringEscalationRules.problem(null, null, today, true, "ACTIVE"), "clearing is always allowed");
        assertNotNull(RecurringEscalationRules.problem(d("0"), day("2027-03-01"), today, false, "ACTIVE"));
        assertNotNull(RecurringEscalationRules.problem(d("-3"), day("2027-03-01"), today, false, "ACTIVE"));
        assertNotNull(RecurringEscalationRules.problem(d("101"), day("2027-03-01"), today, false, "ACTIVE"));
        assertNotNull(RecurringEscalationRules.problem(d("7.555"), day("2027-03-01"), today, false, "ACTIVE"));
        assertNotNull(RecurringEscalationRules.problem(d("7"), null, today, false, "ACTIVE"));
        assertNotNull(RecurringEscalationRules.problem(null, day("2027-03-01"), today, false, "ACTIVE"));
        assertNotNull(RecurringEscalationRules.problem(d("7"), today, today, false, "ACTIVE"), "today is not in the future");
        assertNotNull(RecurringEscalationRules.problem(d("7"), today.plusYears(6), today, false, "ACTIVE"));
        assertNotNull(RecurringEscalationRules.problem(d("7"), day("2027-03-01"), today, true, "ACTIVE"), "variable hours are priced by the hour");
        assertNotNull(RecurringEscalationRules.problem(d("7"), day("2027-03-01"), today, false, "CANCELLED"));
    }

    @Test void theMessageSaysWhatChanged() {
                assertEquals("Yearly price increase applied: Gate rental", RecurringEscalationNotice.title("Gate rental"));
        String m = RecurringEscalationNotice.message("Gate rental", d("7.50"), d("1150.00"), d("1236.25"), day("2027-03-01"), day("2028-03-01"));
        assertTrue(m.contains("went up by 7.5% on 2027-03-01") && m.contains("R 1,236.25") && m.contains("up from R 1,150.00") && m.contains("2028-03-01") && m.contains("Invoices already made are not changed"));
    }

    @Test void theIncreaseIsAppliedAndRecordedBeforeTheOccurrenceIsMadeOrDelayed() throws Exception {
        String s = read("invoicing/application/internal/InvoicingScheduler.java");
        int fire = s.indexOf("private void fireOne"), apply = s.indexOf("applyYearlyIncrease(schedule);", fire), cap = s.indexOf("usageCap.checkAndLock(tenantId)", fire);
        assertTrue(fire > 0 && apply > fire && apply < cap);
        assertTrue(s.contains("schedule.getNextRunAt().atZone(SA).toLocalDate()"), "the day of the occurrence, in South African time");
        assertTrue(s.contains("NotificationType.RECURRING_PRICE_INCREASED"));
    }

    @Test void theServiceRecordsEachIncreaseOnceAndSkipsVariableHours() throws Exception {
        String s = read("invoicing/application/internal/RecurringEscalationService.java");
        assertTrue(s.contains("schedule.isVariableHours()") && s.contains("RecurringEscalationRules.due("));
        assertTrue(s.indexOf("schedule.applyEscalation(occurrenceDay)") < s.indexOf("INSERT INTO inv_recurring_escalations"));
        assertTrue(s.contains("scheduleRepo.findActiveById(tenantId, scheduleId)"), "setting it is scoped to the caller's company");
        assertTrue(s.contains("tenant_id = ? AND schedule_id = ?"));
    }

    @Test void endpointsNeedTheRightPermissions() throws Exception {
        String c = read("invoicing/api/RecurringScheduleController.java");
        int put = c.indexOf("@PutMapping(\"/recurring-schedules/{id}/escalation\")"), get = c.indexOf("@GetMapping(\"/recurring-schedules/{id}/escalations\")");
        assertTrue(put > 0 && c.substring(put, put + 120).contains("hasAuthority('INVOICE_CREATE')"));
        assertTrue(get > 0 && c.substring(get, get + 120).contains("hasAuthority('INVOICE_READ')"));
    }

    @Test void theMigrationStopsTheSameYearBeingRaisedTwice() throws Exception {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V997__recurring_escalation.sql"));
        assertTrue(m.contains("UNIQUE (schedule_id, applied_on)") && m.contains("escalation_percent NUMERIC(5,2)") && m.contains("next_escalation_on DATE"));
    }

    @Test void theEntityAndResponseCarryIt() throws Exception {
        assertTrue(read("invoicing/domain/model/RecurringSchedule.java").contains("@Column(name = \"escalation_percent\", precision = 5, scale = 2)"));
        assertTrue(read("invoicing/dto/RecurringScheduleResponse.java").contains("BigDecimal escalationPercent") && read("invoicing/dto/RecurringScheduleResponse.java").contains("LocalDate nextEscalationOn"));
        assertTrue(read("notifications/domain/model/NotificationType.java").contains("RECURRING_PRICE_INCREASED(INFO, Set.of(IN_APP, EMAIL))"));
    }
}
