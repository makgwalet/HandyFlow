package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Who can be invited to the candidate portal, and what a candidate is shown. */
class RecCandidatePortalRulesTest {

    private static void refused(Runnable r, String code) {
        assertThatThrownBy(r::run).isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    @Test
    void anActiveCandidateWithAnEmailCanBeInvited() {
        RecCandidatePortalRules.checkCanInvite("ACTIVE", "sam@example.com", false);
    }

    @Test
    void doNotContactBlocksTheInvite() {
        refused(() -> RecCandidatePortalRules.checkCanInvite("DO_NOT_CONTACT", "sam@example.com", false), "DO_NOT_CONTACT");
    }

    @Test
    void anEmailIsNeeded() {
        refused(() -> RecCandidatePortalRules.checkCanInvite("ACTIVE", " ", false), "EMAIL_REQUIRED");
        refused(() -> RecCandidatePortalRules.checkCanInvite("ACTIVE", null, false), "EMAIL_REQUIRED");
    }

    @Test
    void aSecondLiveInviteIsRefused() {
        refused(() -> RecCandidatePortalRules.checkCanInvite("ACTIVE", "sam@example.com", true), "ALREADY_INVITED");
    }

    @Test
    void onlyTheInvitedAddressCanAcceptWhileSignedIn() {
        RecCandidatePortalRules.checkAcceptingEmail("sam@example.com", "SAM@example.com");
        refused(() -> RecCandidatePortalRules.checkAcceptingEmail("sam@example.com", "other@example.com"), "INVITE_EMAIL_MISMATCH");
    }

    @Test
    void candidatesSeeFriendlyStatusesNeverInternalStages() {
        assertThat(RecCandidatePortalRules.statusFor("SCREENING")).isEqualTo("Under review");
        assertThat(RecCandidatePortalRules.statusFor("SHORTLISTED")).isEqualTo("Under review");
        assertThat(RecCandidatePortalRules.statusFor("SUBMITTED")).isEqualTo("Put forward to the employer");
        assertThat(RecCandidatePortalRules.statusFor("REJECTED")).isEqualTo("Not progressed");
    }

    @org.junit.jupiter.api.Test
    void aCandidatesOwnDetailsAreCheckedBeforeRecruitersSeeThem() {
        RecCandidatePortalRules.checkOwnDetails("https://linkedin.com/in/sam", new java.math.BigDecimal("35000"), "Gauteng");
        RecCandidatePortalRules.checkOwnDetails(null, null, null);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> RecCandidatePortalRules.checkOwnDetails("javascript:alert(1)", null, null))
                .isInstanceOf(HandyFlowException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> RecCandidatePortalRules.checkOwnDetails("linkedin.com/in/sam", null, null))
                .isInstanceOf(HandyFlowException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> RecCandidatePortalRules.checkOwnDetails(null, new java.math.BigDecimal("99999999"), null))
                .isInstanceOf(HandyFlowException.class);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> RecCandidatePortalRules.checkOwnDetails(null, null, "Narnia"))
                .isInstanceOf(HandyFlowException.class);
    }

    @org.junit.jupiter.api.Test
    void provincesAreTidiedToTheListsSpelling() {
        org.assertj.core.api.Assertions.assertThat(RecCandidatePortalRules.canonicalProvince(" gauteng ")).isEqualTo("Gauteng");
        org.assertj.core.api.Assertions.assertThat(RecCandidatePortalRules.canonicalProvince("kwazulu-natal")).isEqualTo("KwaZulu-Natal");
        org.assertj.core.api.Assertions.assertThat(RecCandidatePortalRules.canonicalProvince("  ")).isNull();
    }
}
