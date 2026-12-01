package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CreBriefAndEnquiryRulesTest {

    @Test @DisplayName("a brief is complete only with objectives, audience and deliverables")
    void briefCompleteness() {
        assertThat(CreBriefRules.missing("Launch", "Students", "Logo")).isEmpty();
        assertThat(CreBriefRules.missing(null, "Students", "Logo")).containsExactly("objectives");
        assertThat(CreBriefRules.missing(" ", "", null)).containsExactly("objectives", "targetAudience", "deliverables");
    }

    @Test @DisplayName("clean trims text and turns blank into null")
    void clean() {
        assertThat(CreBriefRules.clean("  hi ")).isEqualTo("hi");
        assertThat(CreBriefRules.clean("   ")).isNull();
        assertThat(CreBriefRules.clean(null)).isNull();
    }

    @Test @DisplayName("enquiry moves: new can be edited, converted or lost; lost can be reopened; converted is final")
    void enquiryMoves() {
        assertThat(CreEnquiryRules.canEdit("NEW")).isTrue();
        assertThat(CreEnquiryRules.canConvert("NEW")).isTrue();
        assertThat(CreEnquiryRules.canMarkLost("NEW")).isTrue();
        assertThat(CreEnquiryRules.canReopen("LOST")).isTrue();
        for (String a : new String[]{"CONVERTED", "LOST"}) {
            assertThat(CreEnquiryRules.canEdit(a)).isFalse();
            assertThat(CreEnquiryRules.canConvert(a)).isFalse();
            assertThat(CreEnquiryRules.canMarkLost(a)).isFalse();
        }
        assertThat(CreEnquiryRules.canReopen("NEW")).isFalse();
        assertThat(CreEnquiryRules.canReopen("CONVERTED")).isFalse();
    }

    @Test @DisplayName("job types are the ones the database accepts")
    void jobTypes() {
        assertThat(CreEnquiryRules.validJobType("LOGO")).isTrue();
        assertThat(CreEnquiryRules.validJobType(null)).isTrue();
        assertThat(CreEnquiryRules.validJobType("SPACESHIP")).isFalse();
        assertThat(CreEnquiryRules.JOB_TYPES).hasSize(13);
    }
}
