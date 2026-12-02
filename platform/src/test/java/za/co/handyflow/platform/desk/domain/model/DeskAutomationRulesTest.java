package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.desk.domain.model.DeskAutomationRules.Action;
import za.co.handyflow.platform.desk.domain.model.DeskAutomationRules.Conditions;
import za.co.handyflow.platform.desk.domain.model.DeskAutomationRules.TicketFacts;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DeskAutomationRulesTest {

    static final UUID CAT = UUID.randomUUID(), USER = UUID.randomUUID();
    static final Conditions ANY = new Conditions(null, null, null, null, null, null);

    static TicketFacts ticket(String priority, String subject, boolean restricted, String status) {
        return new TicketFacts("HELPDESK", "INCIDENT", priority, CAT, subject, "The printer is jammed", status, restricted);
    }

    static Action assign() { return new Action("ASSIGN_USER", USER, null, null, null, null); }

    @Test
    void aRuleWithNoConditionsMatchesAnyOrdinaryTicket() {
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", ANY, ticket("NORMAL", "Hi", false, "OPEN"), null)).isTrue();
    }

    @Test
    void confidentialAndClosedTicketsAreNeverTouched() {
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", ANY, ticket("NORMAL", "Hi", true, "OPEN"), null)).isFalse();
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", ANY, ticket("NORMAL", "Hi", false, "CLOSED"), null)).isFalse();
    }

    @Test
    void everyConditionThatIsSetMustMatch() {
        TicketFacts t = ticket("HIGH", "Printer down", false, "OPEN");
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", new Conditions(null, null, "high", null, null, null), t, null)).isTrue();
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", new Conditions(null, null, "LOW", null, null, null), t, null)).isFalse();
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", new Conditions("internal", null, null, null, null, null), t, null)).isFalse();
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", new Conditions(null, "incident", null, CAT, null, null), t, null)).isTrue();
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", new Conditions(null, null, null, UUID.randomUUID(), null, null), t, null)).isFalse();
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", new Conditions(null, null, "HIGH", CAT, "PRINTER", null), t, null)).isTrue();
    }

    @Test
    void textIsLookedForInTheSubjectAndTheDescriptionIgnoringCase() {
        TicketFacts t = ticket("NORMAL", "Help", false, "OPEN");
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", new Conditions(null, null, null, null, "JAMMED", null), t, null)).isTrue();
        assertThat(DeskAutomationRules.matches("TICKET_CREATED", new Conditions(null, null, null, null, "scanner", null), t, null)).isFalse();
    }

    @Test
    void theStatusConditionOnlyAppliesToStatusChanges() {
        TicketFacts t = ticket("NORMAL", "Hi", false, "RESOLVED");
        Conditions resolved = new Conditions(null, null, null, null, null, "RESOLVED");
        assertThat(DeskAutomationRules.matches("STATUS_CHANGED", resolved, t, "RESOLVED")).isTrue();
        assertThat(DeskAutomationRules.matches("STATUS_CHANGED", resolved, t, "IN_PROGRESS")).isFalse();
        assertThat(DeskAutomationRules.matches("CUSTOMER_REPLIED", resolved, t, "IN_PROGRESS")).isTrue();
    }

    @Test
    void aRuleNeedsANameATriggerAndAtLeastOneAction() {
        assertThat(DeskAutomationRules.ruleProblem(" ", "TICKET_CREATED", ANY, List.of(assign()))).contains("name");
        assertThat(DeskAutomationRules.ruleProblem("R", "SOMETIMES", ANY, List.of(assign()))).contains("when");
        assertThat(DeskAutomationRules.ruleProblem("R", "TICKET_CREATED", ANY, List.of())).contains("action");
        assertThat(DeskAutomationRules.ruleProblem("R", "TICKET_CREATED", ANY, List.of(assign()))).isNull();
    }

    @Test
    void conditionsAreChecked() {
        assertThat(DeskAutomationRules.ruleProblem("R", "TICKET_CREATED", new Conditions("EMAIL", null, null, null, null, null), List.of(assign()))).contains("channel");
        assertThat(DeskAutomationRules.ruleProblem("R", "TICKET_CREATED", new Conditions(null, null, "HUGE", null, null, null), List.of(assign()))).contains("priority");
        assertThat(DeskAutomationRules.ruleProblem("R", "TICKET_CREATED", new Conditions(null, null, null, null, null, "RESOLVED"), List.of(assign()))).contains("status change");
        assertThat(DeskAutomationRules.ruleProblem("R", "STATUS_CHANGED", new Conditions(null, null, null, null, null, "RESOLVED"), List.of(assign()))).isNull();
    }

    @Test
    void actionsNeedTheirOwnDetail() {
        assertThat(DeskAutomationRules.actionProblem(new Action("ASSIGN_USER", null, null, null, null, null))).isNotNull();
        assertThat(DeskAutomationRules.actionProblem(new Action("ASSIGN_TEAM", null, null, null, null, null))).isNotNull();
        assertThat(DeskAutomationRules.actionProblem(new Action("SET_PRIORITY", null, null, null, "huge", null))).isNotNull();
        assertThat(DeskAutomationRules.actionProblem(new Action("SET_PRIORITY", null, null, null, "urgent", null))).isNull();
        assertThat(DeskAutomationRules.actionProblem(new Action("ADD_NOTE", null, null, null, null, "  "))).isNotNull();
        assertThat(DeskAutomationRules.actionProblem(new Action("DELETE_TICKET", null, null, null, null, null))).isNotNull();
    }

    @Test
    void limitsOnActionsAreEnforced() {
        Action note = new Action("ADD_NOTE", null, null, null, null, "x");
        assertThat(DeskAutomationRules.ruleProblem("R", "TICKET_CREATED", ANY, List.of(note, note, note))).isNull();
        assertThat(DeskAutomationRules.ruleProblem("R", "TICKET_CREATED", ANY, List.of(assign(), assign()))).contains("once");
        List<Action> six = List.of(note, note, note, note, note, note);
        assertThat(DeskAutomationRules.ruleProblem("R", "TICKET_CREATED", ANY, six)).contains("at most 5");
    }
}
