package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CreJobStatusRulesTest {

    private static boolean ok(String from, String action) {
        return CreJobStatusRules.allowed(from, CreJobStatusRules.step(action));
    }

    @Test @DisplayName("the normal path is allowed, in order")
    void normalPath() {
        assertThat(ok("BRIEFING", "START")).isTrue();
        assertThat(ok("IN_PROGRESS", "SEND")).isTrue();
        assertThat(ok("AWAITING_APPROVAL", "APPROVE")).isTrue();
        assertThat(ok("APPROVED", "DELIVER")).isTrue();
        assertThat(ok("AWAITING_APPROVAL", "REVISE")).isTrue();
        assertThat(ok("IN_REVISION", "START")).isTrue();
    }

    @Test @DisplayName("steps cannot be skipped")
    void noSkipping() {
        assertThat(ok("BRIEFING", "DELIVER")).isFalse();
        assertThat(ok("BRIEFING", "APPROVE")).isFalse();
        assertThat(ok("IN_PROGRESS", "APPROVE")).isFalse();
        assertThat(ok("IN_PROGRESS", "DELIVER")).isFalse();
        assertThat(ok("BRIEFING", "SEND")).isFalse();
    }

    @Test @DisplayName("end states accept nothing")
    void endStates() {
        for (String s : new String[]{"DELIVERED", "INVOICED", "CANCELLED"}) {
            for (String a : new String[]{"START", "SEND", "REVISE", "APPROVE", "DELIVER", "CANCEL"}) {
                assertThat(ok(s, a)).as(s + " " + a).isFalse();
            }
        }
    }

    @Test @DisplayName("a live job can be cancelled, an unknown action has no step, and action names ignore case")
    void cancelAndUnknown() {
        assertThat(ok("APPROVED", "CANCEL")).isTrue();
        assertThat(ok("briefing".toUpperCase(), "start")).isTrue();
        assertThat(CreJobStatusRules.step("EXPLODE")).isNull();
        assertThat(CreJobStatusRules.step(null)).isNull();
    }

    @Test @DisplayName("a proof can be added to a live job but not to a delivered, invoiced or cancelled one")
    void proofUpload() {
        assertThat(CreJobStatusRules.canReceiveProof("BRIEFING")).isTrue();
        assertThat(CreJobStatusRules.canReceiveProof("IN_REVISION")).isTrue();
        assertThat(CreJobStatusRules.canReceiveProof("DELIVERED")).isFalse();
        assertThat(CreJobStatusRules.canReceiveProof("INVOICED")).isFalse();
        assertThat(CreJobStatusRules.canReceiveProof("CANCELLED")).isFalse();
    }
}
