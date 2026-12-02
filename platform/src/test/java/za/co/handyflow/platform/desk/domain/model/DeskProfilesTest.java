package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DeskProfilesTest {

    @Test void businessHelpdeskOffersComplaintsAndMaintenanceButNotAccess() {
        assertThat(DeskProfiles.typesFor(DeskProfiles.BUSINESS_HELPDESK))
                .contains("INCIDENT", "SERVICE_REQUEST", "ENQUIRY", "COMPLAINT", "INTERNAL", "MAINTENANCE", "VENDOR_QUERY")
                .doesNotContain("ACCESS");
    }

    @Test void esmOffersAccessButNotComplaints() {
        assertThat(DeskProfiles.typesFor(DeskProfiles.IT_ESM))
                .contains("INCIDENT", "SERVICE_REQUEST", "ENQUIRY", "ACCESS")
                .doesNotContain("COMPLAINT", "MAINTENANCE");
    }

    @Test void validation() {
        assertThat(DeskProfiles.isValidProfile("IT_ESM")).isTrue();
        assertThat(DeskProfiles.isValidProfile("OTHER")).isFalse();
        assertThat(DeskProfiles.isTypeAllowed("IT_ESM", "COMPLAINT")).isFalse();
        assertThat(DeskProfiles.isTypeAllowed(null, "COMPLAINT")).isTrue(); // unknown profile behaves as the business helpdesk
        assertThat(DeskProfiles.isTypeAllowed("IT_ESM", null)).isFalse();
        assertThat(DeskProfiles.typesFor("IT_ESM")).contains(DeskProfiles.DEFAULT_TYPE);
    }
}
