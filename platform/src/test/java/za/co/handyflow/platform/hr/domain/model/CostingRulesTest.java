package za.co.handyflow.platform.hr.domain.model;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Cost centres and pay groups (audit 3.13): codes, names, and which runs may overlap. */
class CostingRulesTest {

    @Test
    void codesAreShortAndPlain() {
        assertThat(CostingRules.codeProblem("OPS-01") == null).isTrue();
        assertThat(CostingRules.codeProblem("a.b_c") == null).isTrue();
        assertThat(CostingRules.codeProblem(null) != null).isTrue();
        assertThat(CostingRules.codeProblem("  ") != null).isTrue();
        assertThat(CostingRules.codeProblem("A".repeat(20)) == null).isTrue();
        assertThat(CostingRules.codeProblem("A".repeat(21)) != null).isTrue();
        assertThat(CostingRules.codeProblem("OPS 01") != null).isTrue();
        assertThat(CostingRules.codeProblem("OPS/01") != null).isTrue();
        assertThat(CostingRules.normaliseCode("  ops-01 ").equals("OPS-01")).isTrue();
        assertThat(CostingRules.normaliseCode(null) == null).isTrue();
    }

    @Test
    void namesAndReasonsAreChecked() {
        assertThat(CostingRules.nameProblem("Head office") == null).isTrue();
        assertThat(CostingRules.nameProblem(" ") != null).isTrue();
        assertThat(CostingRules.nameProblem(null) != null).isTrue();
        assertThat(CostingRules.nameProblem("n".repeat(100)) == null).isTrue();
        assertThat(CostingRules.nameProblem("n".repeat(101)) != null).isTrue();
        assertThat(CostingRules.reasonProblem("moved to depot") == null).isTrue();
        assertThat(CostingRules.reasonProblem("no") != null).isTrue();
        assertThat(CostingRules.reasonProblem(null) != null).isTrue();
    }

    @Test
    void aRunForEveryoneClashesWithAnyRunAndAGroupRunOnlyWithItsOwnKind() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        assertThat(CostingRules.scopesClash(null, null)).isTrue();
        assertThat(CostingRules.scopesClash(null, a)).isTrue();   // an everyone-run exists, a group run would pay some twice
        assertThat(CostingRules.scopesClash(a, null)).isTrue();   // a group run exists, an everyone-run would pay its members twice
        assertThat(CostingRules.scopesClash(a, a)).isTrue();
        assertThat(CostingRules.scopesClash(a, b)).isFalse();
    }
}
