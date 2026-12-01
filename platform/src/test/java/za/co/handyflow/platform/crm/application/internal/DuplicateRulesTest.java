package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class DuplicateRulesTest {
    @Test
    void theWarningNamesBothAndSaysHowToGoOn() {
        String m = DuplicateRules.similarMessage("Acme Plumbing Durban", "Acme Plumbing Umhlanga");
        assertThat(m).startsWith("A customer named 'Acme Plumbing Durban' already exists and looks very similar to 'Acme Plumbing Umhlanga'.")
                .contains("choose Create anyway").contains("open the existing record");
    }

    @Test
    void onlyTheSimilarNameWarningCanBeOverridden() {
        assertThat(DuplicateRules.isSimilarWarning(DuplicateRules.similarMessage("A", "B"))).isTrue();
        assertThat(DuplicateRules.isSimilarWarning("A customer with email 'a@b.co' already exists")).isFalse();
        assertThat(DuplicateRules.isSimilarWarning(null)).isFalse();
        assertThat(DuplicateRules.isSimilarWarning("Name is required")).isFalse();
    }

    @Test
    void anEnquiryNoteKeepsTheDetailsAndIsLimited() {
        String n = DuplicateRules.enquiryNote("Contact: Thabo\nMessage: need a quote");
        assertThat(n).startsWith("New enquiry through the web form from an existing customer.").contains("Message: need a quote");
        assertThat(DuplicateRules.enquiryNote("x".repeat(5000)).length()).isEqualTo(2000);
        assertThat(DuplicateRules.enquiryNote(null)).startsWith("New enquiry");
    }

    @Test
    void aFlaggedLeadPointsAtTheDuplicatesScreen() {
        assertThat(DuplicateRules.possibleDuplicateNote("Acme")).contains("'Acme'").contains("Duplicates screen");
    }
}
