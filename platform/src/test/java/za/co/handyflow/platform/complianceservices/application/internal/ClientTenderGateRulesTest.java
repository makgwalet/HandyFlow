package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.complianceservices.application.internal.ClientTenderGateRules.RequirementFacts;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ClientTenderGateRulesTest {

    private static RequirementFacts r(String name, String status, boolean mandatory, boolean disqualifying) { return new RequirementFacts(name, status, mandatory, disqualifying); }

    @Test
    @DisplayName("settled lines block nothing")
    void settled() {
        var a = ClientTenderGateRules.assess(List.of(r("A", "MET", true, true), r("B", "NOT_APPLICABLE", true, false)));
        assertThat(a.blockers()).isEmpty();
        assertThat(a.notes()).isEmpty();
    }

    @Test
    @DisplayName("mandatory missing and unreviewed lines are counted separately")
    void mandatoryCounts() {
        var a = ClientTenderGateRules.assess(List.of(r("A", "MISSING", true, false), r("B", "MISSING", true, false), r("C", "PENDING_REVIEW", true, false)));
        assertThat(a.blockers()).containsExactly("2 mandatory requirements are marked Missing.", "1 mandatory requirement has not been reviewed yet.");
    }

    @Test
    @DisplayName("a disqualifying line is reported once, by name, and not counted again as mandatory")
    void disqualifyingNamed() {
        var a = ClientTenderGateRules.assess(List.of(r("CSD registration", "MISSING", true, true)));
        assertThat(a.blockers()).hasSize(1);
        assertThat(a.blockers().get(0)).contains("1 disqualifying requirement is not met").contains("CSD registration");
    }

    @Test
    @DisplayName("more than three disqualifying names are shortened")
    void namesShortened() {
        var a = ClientTenderGateRules.assess(List.of(r("A", "MISSING", false, true), r("B", "MISSING", false, true), r("C", "MISSING", false, true), r("D", "MISSING", false, true), r("E", "MISSING", false, true)));
        assertThat(a.blockers().get(0)).contains("5 disqualifying requirements").contains("and 2 more");
    }

    @Test
    @DisplayName("open optional lines are only a note")
    void optionalIsNote() {
        var a = ClientTenderGateRules.assess(List.of(r("A", "MISSING", false, false)));
        assertThat(a.blockers()).isEmpty();
        assertThat(a.notes()).containsExactly("1 optional requirement is still open.");
    }
}
