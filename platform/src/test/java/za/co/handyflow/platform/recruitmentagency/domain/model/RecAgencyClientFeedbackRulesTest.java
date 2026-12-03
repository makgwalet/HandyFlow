package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RecAgencyClientFeedbackRulesTest {

    @Test
    void feedbackIsTidied() {
        var c = RecAgencyClientFeedbackRules.check(" proceed ", 4, "  Great fit ", " Pat Naidoo ");
        assertThat(c.verdict()).isEqualTo("PROCEED");
        assertThat(c.comment()).isEqualTo("Great fit");
        assertThat(c.givenBy()).isEqualTo("Pat Naidoo");
        assertThat(RecAgencyClientFeedbackRules.check("HOLD", null, null, "Pat").comment()).isNull();
    }

    @Test
    void aVerdictAndWhoGaveItAreRequired() {
        assertThatThrownBy(() -> RecAgencyClientFeedbackRules.check(null, null, null, "Pat")).hasMessageContaining("proceed, hold or reject");
        assertThatThrownBy(() -> RecAgencyClientFeedbackRules.check("MAYBE", null, null, "Pat")).hasMessageContaining("proceed, hold or reject");
        assertThatThrownBy(() -> RecAgencyClientFeedbackRules.check("PROCEED", null, null, " ")).hasMessageContaining("who at the client");
    }

    @Test
    void aRejectionMustSayWhy() {
        assertThatThrownBy(() -> RecAgencyClientFeedbackRules.check("REJECT", null, " ", "Pat")).hasMessageContaining("why");
        assertThat(RecAgencyClientFeedbackRules.check("REJECT", null, "Not enough experience", "Pat").verdict()).isEqualTo("REJECT");
    }

    @Test
    void ratingAndCommentLengthAreLimited() {
        assertThatThrownBy(() -> RecAgencyClientFeedbackRules.check("HOLD", 0, null, "Pat")).hasMessageContaining("1 to 5");
        assertThatThrownBy(() -> RecAgencyClientFeedbackRules.check("HOLD", 6, null, "Pat")).hasMessageContaining("1 to 5");
        assertThatThrownBy(() -> RecAgencyClientFeedbackRules.check("HOLD", null, "x".repeat(1001), "Pat")).hasMessageContaining("too long");
        assertThat(RecAgencyClientFeedbackRules.check("HOLD", null, null, "n".repeat(300)).givenBy()).hasSize(200);
    }
}
