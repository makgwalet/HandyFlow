package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.application.internal.LeadConditions.Condition;
import za.co.handyflow.platform.crm.application.internal.LeadConditions.Facts;
import za.co.handyflow.platform.crm.domain.model.ConditionField;
import za.co.handyflow.platform.crm.domain.model.ConditionOp;
import za.co.handyflow.platform.crm.domain.model.LeadSource;
import za.co.handyflow.platform.crm.domain.model.LeadStage;
import za.co.handyflow.platform.crm.domain.model.WorkflowAction;
import za.co.handyflow.platform.crm.domain.model.WorkflowTrigger;

/**
 * One lead's life through the rules, in the order the application runs them: a web form is cleaned, the lead is scored, routed to a
 * person, picked up by workflows when it is created and when it is won. Each rule class has its own tests; this checks that they agree
 * when chained, and that the same facts feed all of them.
 */
class CrmLeadFlowTest {
    private static UUID id(int i) { return new UUID(0, i); }
    private static Condition c(ConditionField f, ConditionOp o, String v) { return new Condition(f, o, v); }

    private static final List<LeadScoring.Rule> SCORING = List.of(
            new LeadScoring.Rule("Came from the website", c(ConditionField.SOURCE, ConditionOp.EQ, "WEBSITE"), 20),
            new LeadScoring.Rule("Has an email", c(ConditionField.HAS_EMAIL, ConditionOp.EQ, "true"), 15),
            new LeadScoring.Rule("Has a phone", c(ConditionField.HAS_PHONE, ConditionOp.EQ, "true"), 15),
            new LeadScoring.Rule("Big deal", c(ConditionField.DEAL_VALUE, ConditionOp.GTE, "50000"), 20));

    @Test void aGoodWebLeadIsCleanedScoredRoutedAndPickedUp() {
        LeadCaptureRules.Clean clean = LeadCaptureRules.clean("Thabo", "Tau Mining", "Thabo@TauMining.co.za", "+27 11 234 5678", "Need 40 pumps", "website", LeadSource.OTHER);
        assertThat(clean.recordName()).isEqualTo("Tau Mining");
        assertThat(clean.email()).isEqualTo("thabo@taumining.co.za");
        assertThat(clean.source()).isEqualTo(LeadSource.WEBSITE);

        Facts facts = new Facts(clean.source(), LeadStage.NEW, new BigDecimal("80000"), clean.email() != null, clean.phone() != null, false, Set.of());

        LeadScoring.Result score = LeadScoring.score(SCORING, facts);
        assertThat(score.score()).isEqualTo(70);
        assertThat(score.band()).isEqualTo("HOT");
        assertThat(score.reasons().size()).isEqualTo(4);

        LeadRouting.Rule big = new LeadRouting.Rule(id(1), 1, c(ConditionField.DEAL_VALUE, ConditionOp.GTE, "50000"), List.of(id(11), id(12)), 0);
        LeadRouting.Rule rest = new LeadRouting.Rule(id(2), 2, null, List.of(id(21)), 0);
        var first = LeadRouting.choose(List.of(rest, big), facts, u -> true);
        assertThat(first.isPresent()).isTrue();
        assertThat(first.get().ruleId()).isEqualTo(id(1));
        assertThat(first.get().assignee()).isEqualTo(id(11));
        assertThat(first.get().newIndex()).isEqualTo(1);

        // the next big lead goes to the second person, because the pointer moved
        LeadRouting.Rule moved = new LeadRouting.Rule(id(1), 1, big.condition(), big.assignees(), first.get().newIndex());
        assertThat(LeadRouting.choose(List.of(moved, rest), facts, u -> true).get().assignee()).isEqualTo(id(12));

        WorkflowRules.Workflow onCreate = new WorkflowRules.Workflow(WorkflowTrigger.LEAD_CREATED, null,
                c(ConditionField.DEAL_VALUE, ConditionOp.GTE, "50000"), WorkflowAction.NOTIFY_OWNER, null, null, null);
        assertThat(WorkflowRules.applies(onCreate, WorkflowTrigger.LEAD_CREATED, null, facts)).isTrue();
        assertThat(WorkflowRules.applies(onCreate, WorkflowTrigger.STAGE_CHANGED, LeadStage.WON, facts)).isFalse();
    }

    @Test void afterRoutingTheLeadHasAnOwnerAndNoLongerMatchesAnUnownedRule() {
        Facts unowned = new Facts(LeadSource.WEBSITE, LeadStage.NEW, null, true, true, false, Set.of());
        Facts owned = new Facts(LeadSource.WEBSITE, LeadStage.NEW, null, true, true, true, Set.of());
        Condition needsOwner = c(ConditionField.HAS_OWNER, ConditionOp.EQ, "false");
        assertThat(LeadConditions.matches(needsOwner, unowned)).isTrue();
        assertThat(LeadConditions.matches(needsOwner, owned)).isFalse();
    }

    @Test void routingSkipsSomeoneWhoLeftAndTheNextRuleCoversWhenNobodyIsLeft() {
        Facts facts = new Facts(LeadSource.REFERRAL, LeadStage.NEW, null, true, false, false, Set.of());
        LeadRouting.Rule team = new LeadRouting.Rule(id(1), 1, null, List.of(id(11), id(12)), 0);
        LeadRouting.Rule fallback = new LeadRouting.Rule(id(2), 2, null, List.of(id(21)), 0);
        assertThat(LeadRouting.choose(List.of(team, fallback), facts, u -> !u.equals(id(11))).get().assignee()).isEqualTo(id(12));
        assertThat(LeadRouting.choose(List.of(team, fallback), facts, u -> u.equals(id(21))).get().ruleId()).isEqualTo(id(2));
        assertThat(LeadRouting.choose(List.of(team, fallback), facts, u -> false).isPresent()).isFalse();
    }

    @Test void aWinWorkflowFiresOnlyForTheStageItWasBuiltFor() {
        Facts facts = new Facts(LeadSource.WEBSITE, LeadStage.QUALIFIED, new BigDecimal("1000"), true, true, true, Set.of("vip"));
        WorkflowRules.Workflow onWon = new WorkflowRules.Workflow(WorkflowTrigger.STAGE_CHANGED, LeadStage.WON, null, WorkflowAction.ADD_TAG, "customer", null, null);
        assertThat(WorkflowRules.applies(onWon, WorkflowTrigger.STAGE_CHANGED, LeadStage.WON, facts)).isTrue();
        assertThat(WorkflowRules.applies(onWon, WorkflowTrigger.STAGE_CHANGED, LeadStage.LOST, facts)).isFalse();
    }
}
