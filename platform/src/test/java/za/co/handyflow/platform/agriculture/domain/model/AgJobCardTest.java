package za.co.handyflow.platform.agriculture.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Pure entity-behaviour tests, no Spring context (same convention as AgScoutingRecordTest). */
class AgJobCardTest {

    private static final TenantId TENANT = TenantId.of(UUID.randomUUID());
    private static final UUID FARM = UUID.randomUUID();
    private static final UUID WORKER = UUID.randomUUID();
    private static final UUID BOSS = UUID.randomUUID();

    private static AgJobCard card() {
        return AgJobCard.create(TENANT, FARM, "  Fix the camp 4 fence ", "Posts at the north end", "fencing", null, LocalDate.of(2026, 12, 30), null, null, null);
    }

    @Test
    @DisplayName("a new card is open, unassigned, normal priority, with a trimmed title")
    void newCard() {
        AgJobCard c = card();
        assertEquals("OPEN", c.getStatus());
        assertEquals("Fix the camp 4 fence", c.getTitle());
        assertEquals("FENCING", c.getTaskType());
        assertEquals("NORMAL", c.getPriority());
        assertNull(c.getAssignedTo());
        assertEquals(FARM, c.getFarmId());
    }

    @Test
    @DisplayName("a card without a title, tenant or farm is refused")
    void refusals() {
        assertThrows(IllegalArgumentException.class, () -> AgJobCard.create(TENANT, FARM, " ", null, null, null, null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> AgJobCard.create(null, FARM, "x", null, null, null, null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> AgJobCard.create(TENANT, null, "x", null, null, null, null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> AgJobCard.create(TENANT, FARM, "x", null, "DANCING", null, null, null, null, null));
    }

    @Test
    @DisplayName("assign, start, hand in, approve: each step sets who and when, and the card is then locked")
    void fullRun() {
        AgJobCard c = card();
        c.assign(WORKER, "Thabo M");
        assertEquals("ASSIGNED", c.getStatus());
        assertEquals(WORKER, c.getAssignedTo());
        assertNotNull(c.getAssignedAt());
        c.start();
        assertEquals("IN_PROGRESS", c.getStatus());
        assertNotNull(c.getStartedAt());
        c.submit("  done, gate closed ");
        assertEquals("SUBMITTED", c.getStatus());
        assertEquals("done, gate closed", c.getCompletionNote());
        assertNotNull(c.getSubmittedAt());
        c.approve(BOSS, "Sipho K");
        assertEquals("APPROVED", c.getStatus());
        assertEquals(BOSS, c.getApprovedBy());
        assertEquals("Sipho K", c.getApprovedByName());
        assertNotNull(c.getApprovedAt());
        // locked
        assertThrows(IllegalStateException.class, () -> c.edit("New", null, null, null, null, null, null, null));
        assertThrows(IllegalStateException.class, () -> c.assign(BOSS, "x"));
        assertThrows(IllegalStateException.class, () -> c.cancel("because"));
        assertThrows(IllegalStateException.class, () -> c.sendBack("because"));
        assertThrows(IllegalStateException.class, c::start);
        assertEquals("APPROVED", c.getStatus());
    }

    @Test
    @DisplayName("a card cannot be approved before it is handed in, and cannot be started before it is given to someone")
    void noSkipping() {
        AgJobCard c = card();
        assertThrows(IllegalStateException.class, c::start);
        assertThrows(IllegalStateException.class, () -> c.approve(BOSS, "x"));
        c.assign(WORKER, "Thabo M");
        assertThrows(IllegalStateException.class, () -> c.approve(BOSS, "x"));
        assertEquals("ASSIGNED", c.getStatus());
    }

    @Test
    @DisplayName("sending back needs a reason, returns the card to the worker and clears the hand-in time; it can be handed in again")
    void sendBack() {
        AgJobCard c = card();
        c.assign(WORKER, "Thabo M");
        c.start();
        c.submit(null);
        assertThrows(IllegalArgumentException.class, () -> c.sendBack("  "));
        assertEquals("SUBMITTED", c.getStatus());
        c.sendBack("Gate still open");
        assertEquals("IN_PROGRESS", c.getStatus());
        assertEquals("Gate still open", c.getReturnReason());
        assertNotNull(c.getReturnedAt());
        assertNull(c.getSubmittedAt());
        c.submit("closed now");
        assertEquals("SUBMITTED", c.getStatus());
    }

    @Test
    @DisplayName("cancelling needs a reason and is final")
    void cancel() {
        AgJobCard c = card();
        assertThrows(IllegalArgumentException.class, () -> c.cancel(null));
        c.cancel("Not needed any more");
        assertEquals("CANCELLED", c.getStatus());
        assertEquals("Not needed any more", c.getCancelReason());
        assertNotNull(c.getCancelledAt());
        assertThrows(IllegalStateException.class, () -> c.assign(WORKER, "x"));
    }

    @Test
    @DisplayName("giving a started card to someone else puts it back to assigned; giving it to the same person keeps it going")
    void reassign() {
        AgJobCard c = card();
        c.assign(WORKER, "Thabo M");
        c.start();
        c.assign(WORKER, "Thabo M");
        assertEquals("IN_PROGRESS", c.getStatus());
        UUID other = UUID.randomUUID();
        c.assign(other, "Lerato D");
        assertEquals("ASSIGNED", c.getStatus());
        assertNull(c.getStartedAt());
        assertEquals(other, c.getAssignedTo());
        assertThrows(IllegalArgumentException.class, () -> c.assign(null, "x"));
    }

    @Test
    @DisplayName("a card can be edited while it is open or being worked, not once handed in")
    void edit() {
        AgJobCard c = card();
        c.edit("Fix the camp 5 fence", "New posts", "MAINTENANCE", "HIGH", null, null, null, null);
        assertEquals("Fix the camp 5 fence", c.getTitle());
        assertEquals("HIGH", c.getPriority());
        assertNull(c.getDueDate());
        c.assign(WORKER, "Thabo M");
        c.submit(null);
        assertThrows(IllegalStateException.class, () -> c.edit("x", null, null, null, null, null, null, null));
    }

    @Test
    @DisplayName("a checklist step is ticked with who and when, and un-ticking clears them")
    void checklistItem() {
        AgJobCardItem i = AgJobCardItem.create(TENANT, UUID.randomUUID(), 1, "  Close the gate ");
        assertEquals("Close the gate", i.getText());
        assertFalse(i.isDone());
        i.setDone(true, WORKER, "Thabo M");
        assertTrue(i.isDone());
        assertEquals(WORKER, i.getDoneBy());
        assertNotNull(i.getDoneAt());
        i.setDone(false, WORKER, "Thabo M");
        assertFalse(i.isDone());
        assertNull(i.getDoneBy());
        assertNull(i.getDoneAt());
        assertThrows(IllegalArgumentException.class, () -> AgJobCardItem.create(TENANT, UUID.randomUUID(), 1, " "));
    }

    @Test
    @DisplayName("hours are kept to two decimals and must be more than nothing and at most a day")
    void hours() {
        AgJobCardTime t = AgJobCardTime.create(TENANT, UUID.randomUUID(), WORKER, "Thabo M", LocalDate.of(2026, 12, 26), new BigDecimal("7.505"), null);
        assertEquals(new BigDecimal("7.51"), t.getHours());
        assertThrows(IllegalArgumentException.class, () -> AgJobCardTime.create(TENANT, UUID.randomUUID(), WORKER, "x", LocalDate.of(2026, 12, 26), BigDecimal.ZERO, null));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardTime.create(TENANT, UUID.randomUUID(), WORKER, "x", LocalDate.of(2026, 12, 26), new BigDecimal("25"), null));
    }
}
