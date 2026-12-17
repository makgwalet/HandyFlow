package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static za.co.handyflow.platform.pos.application.internal.PosLoyaltyRules.*;

class PosLoyaltyRulesTest {

    @Test void enrolmentNeedsTheProgrammeOnAFoundUnblockedCustomerWithRecordedConsent() {
        assertThat(enrolProblem(true, true, false, true)).isNull();
        assertThat(enrolProblem(false, true, false, true)).contains("not turned on");
        assertThat(enrolProblem(true, false, false, true)).contains("not found");
        assertThat(enrolProblem(true, true, true, true)).contains("blocked");
        assertThat(enrolProblem(true, true, false, false)).isEqualTo(NEEDS_CONSENT).contains("LOYALTY");
    }

    @Test void theProgrammeBeingOffComesFirstSoNothingAboutACustomerIsRevealed() {
        assertThat(enrolProblem(false, false, true, false)).contains("not turned on");
    }

    @Test void aMemberIsWithdrawnOnceAndWithAReason() {
        assertThat(withdrawProblem(ACTIVE, "Asked to leave")).isNull();
        assertThat(withdrawProblem(ACTIVE, " ")).contains("why");
        assertThat(withdrawProblem(ACTIVE, null)).contains("why");
        assertThat(withdrawProblem(WITHDRAWN, "x")).contains("already");
    }

    @Test void theSettingsNeedAnAnswer() {
        assertThat(settingsProblem(true)).isNull();
        assertThat(settingsProblem(false)).isNull();
        assertThat(settingsProblem(null)).isNotNull();
    }
}
