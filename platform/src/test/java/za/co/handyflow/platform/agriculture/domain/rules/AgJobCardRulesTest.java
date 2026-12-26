package za.co.handyflow.platform.agriculture.domain.rules;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.agriculture.domain.rules.AgJobCardRules.Action;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AgJobCardRulesTest {

    private static boolean allowed(String status, Action a) {
        try { AgJobCardRules.require(status, a); return true; } catch (IllegalStateException e) { return false; }
    }

    @Test
    @DisplayName("an approved or cancelled card never changes: no action is allowed on it")
    void closedCardsAreLocked() {
        for (String closed : List.of("APPROVED", "CANCELLED"))
            for (Action a : Action.values()) assertThat(allowed(closed, a)).as(closed + " " + a).isFalse();
    }

    @Test
    @DisplayName("the order of work: assign, start, hand in, approve")
    void normalPath() {
        assertThat(allowed("OPEN", Action.ASSIGN)).isTrue();
        assertThat(allowed("ASSIGNED", Action.START)).isTrue();
        assertThat(allowed("IN_PROGRESS", Action.SUBMIT)).isTrue();
        assertThat(allowed("SUBMITTED", Action.APPROVE)).isTrue();
        assertThat(AgJobCardRules.after(Action.ASSIGN)).isEqualTo("ASSIGNED");
        assertThat(AgJobCardRules.after(Action.START)).isEqualTo("IN_PROGRESS");
        assertThat(AgJobCardRules.after(Action.SUBMIT)).isEqualTo("SUBMITTED");
        assertThat(AgJobCardRules.after(Action.APPROVE)).isEqualTo("APPROVED");
        assertThat(AgJobCardRules.after(Action.SEND_BACK)).isEqualTo("IN_PROGRESS");
        assertThat(AgJobCardRules.after(Action.CANCEL)).isEqualTo("CANCELLED");
    }

    @Test
    @DisplayName("nothing is skipped: an unstarted card cannot be approved, an open card cannot be started, a handed-in card cannot be worked")
    void noShortcuts() {
        assertThat(allowed("OPEN", Action.START)).isFalse();
        assertThat(allowed("OPEN", Action.SUBMIT)).isFalse();
        assertThat(allowed("ASSIGNED", Action.APPROVE)).isFalse();
        assertThat(allowed("IN_PROGRESS", Action.APPROVE)).isFalse();
        assertThat(allowed("OPEN", Action.APPROVE)).isFalse();
        assertThat(allowed("IN_PROGRESS", Action.START)).isFalse();
        assertThat(allowed("SUBMITTED", Action.SUBMIT)).isFalse();
        assertThat(allowed("SUBMITTED", Action.TICK_ITEM)).isFalse();
        assertThat(allowed("SUBMITTED", Action.ADD_TIME)).isFalse();
        assertThat(allowed("SUBMITTED", Action.REMOVE_TIME)).isFalse();
        assertThat(allowed("SUBMITTED", Action.EDIT)).isFalse();
        assertThat(allowed("SUBMITTED", Action.ADD_ITEM)).isFalse();
        assertThat(allowed("OPEN", Action.SEND_BACK)).isFalse();
        assertThat(allowed("IN_PROGRESS", Action.SEND_BACK)).isFalse();
    }

    @Test
    @DisplayName("hours and checklist ticks need a card that is being worked; photos may also be added to a handed-in card")
    void workActions() {
        for (String s : List.of("ASSIGNED", "IN_PROGRESS")) {
            assertThat(allowed(s, Action.TICK_ITEM)).isTrue();
            assertThat(allowed(s, Action.ADD_TIME)).isTrue();
        }
        assertThat(allowed("OPEN", Action.TICK_ITEM)).isFalse();
        assertThat(allowed("OPEN", Action.ADD_TIME)).isFalse();
        assertThat(allowed("SUBMITTED", Action.ADD_PHOTO)).isTrue();
        assertThat(allowed("APPROVED", Action.ADD_PHOTO)).isFalse();
    }

    @Test
    @DisplayName("a handed-in card can still be cancelled")
    void cancel() {
        for (String s : List.of("OPEN", "ASSIGNED", "IN_PROGRESS", "SUBMITTED")) assertThat(allowed(s, Action.CANCEL)).as(s).isTrue();
    }

    @Test
    @DisplayName("a supervisor sees every card, a worker only their own, and a card nobody holds is seen only by a supervisor")
    void visibility() {
        UUID worker = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        assertThat(AgJobCardRules.mayView(true, other, worker)).isTrue();
        assertThat(AgJobCardRules.mayView(false, worker, worker)).isTrue();
        assertThat(AgJobCardRules.mayView(false, other, worker)).isFalse();
        assertThat(AgJobCardRules.mayView(false, worker, null)).isFalse();
        assertThat(AgJobCardRules.mayView(false, null, null)).isFalse();
        assertThat(AgJobCardRules.mayWork(false, other, worker)).isFalse();
        assertThat(AgJobCardRules.mayWork(true, other, worker)).isTrue();
    }

    @Test
    @DisplayName("title, type, priority and status filter")
    void inputs() {
        assertThat(AgJobCardRules.title("  Fix the camp 4 fence ")).isEqualTo("Fix the camp 4 fence");
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.title("  "));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.title(null));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.title("x".repeat(201)));
        assertThat(AgJobCardRules.title("x".repeat(200))).isEqualTo("x".repeat(200));
        assertThat(AgJobCardRules.taskType(null)).isEqualTo("GENERAL");
        assertThat(AgJobCardRules.taskType("spraying")).isEqualTo("SPRAYING");
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.taskType("DANCING"));
        assertThat(AgJobCardRules.priority(null)).isEqualTo("NORMAL");
        assertThat(AgJobCardRules.priority("high")).isEqualTo("HIGH");
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.priority("URGENT"));
        assertThat(AgJobCardRules.statusFilter(null)).isEqualTo("");
        assertThat(AgJobCardRules.statusFilter(" submitted ")).isEqualTo("SUBMITTED");
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.statusFilter("DONE"));
    }

    @Test
    @DisplayName("a reason is required to send back or cancel; a hand-in note is optional; long text is refused")
    void notes() {
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.note("   ", true, "a reason"));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.note(null, true, "a reason"));
        assertThat(AgJobCardRules.note(" photo attached ", true, "a reason")).isEqualTo("photo attached");
        assertThat(AgJobCardRules.note("  ", false, "a note")).isNull();
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.note("x".repeat(501), false, "a note"));
        assertThat(AgJobCardRules.instructions(null)).isNull();
        assertThat(AgJobCardRules.instructions("x".repeat(2000))).isEqualTo("x".repeat(2000));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.instructions("x".repeat(2001)));
        assertThat(AgJobCardRules.itemText(" Close the gate ")).isEqualTo("Close the gate");
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.itemText(""));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.itemText("x".repeat(301)));
        AgJobCardRules.requireRoomForItem(49);
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.requireRoomForItem(50));
    }

    @Test
    @DisplayName("hours: more than nothing after rounding, at most a day, two decimals")
    void hours() {
        assertThat(AgJobCardRules.hours(new BigDecimal("7.5")).toPlainString()).isEqualTo("7.50");
        assertThat(AgJobCardRules.hours(new BigDecimal("24")).toPlainString()).isEqualTo("24.00");
        assertThat(AgJobCardRules.hours(new BigDecimal("0.005")).toPlainString()).isEqualTo("0.01");
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.hours(new BigDecimal("0.004")));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.hours(BigDecimal.ZERO));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.hours(new BigDecimal("-1")));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.hours(new BigDecimal("24.01")));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.hours(null));
    }

    @Test
    @DisplayName("the day worked is not in the future and not before the card existed")
    void workDate() {
        LocalDate today = LocalDate.of(2026, 12, 26);
        LocalDate created = LocalDate.of(2026, 12, 20);
        AgJobCardRules.requireWorkDate(today, today, created);
        AgJobCardRules.requireWorkDate(created, today, created);
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.requireWorkDate(today.plusDays(1), today, created));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.requireWorkDate(created.minusDays(1), today, created));
        assertThrows(IllegalArgumentException.class, () -> AgJobCardRules.requireWorkDate(null, today, created));
    }
}
