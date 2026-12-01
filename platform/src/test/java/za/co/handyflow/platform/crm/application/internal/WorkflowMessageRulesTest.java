package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.domain.model.LeadStage;

class WorkflowMessageRulesTest {
    @Test void titleSaysWhatItIsAbout() {
        assertThat(WorkflowMessageRules.title(" Acme Plumbing ").equals("Update on Acme Plumbing")).isTrue();
        assertThat(WorkflowMessageRules.title(null).equals("Update on a lead")).isTrue();
    }

    @Test void messageAddsWhereTheLeadStands() {
        String m = WorkflowMessageRules.message("Call them today", LeadStage.QUALIFIED, new BigDecimal("12500"));
        assertThat(m.equals("Call them today\nStage: Qualified · Deal value: R 12 500")).isTrue();
    }

    @Test void missingFactsAreLeftOut() {
        assertThat(WorkflowMessageRules.message("Hi", null, null).equals("Hi")).isTrue();
        assertThat(WorkflowMessageRules.message("Hi", LeadStage.NEW, BigDecimal.ZERO).equals("Hi\nStage: New")).isTrue();
        assertThat(WorkflowMessageRules.message(null, LeadStage.NEW, null).equals("Stage: New")).isTrue();
    }
}
