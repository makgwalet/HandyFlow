package za.co.handyflow.platform.recruitmentagency.dto;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CandidatePoolFilterTest {

    @Test
    void noFilterMeansEmptyTextAndZero() {
        var c = CandidatePoolFilter.NONE.cleaned();
        assertThat(c.search()).isEmpty();
        assertThat(c.city()).isEmpty();
        assertThat(c.province()).isEmpty();
        assertThat(c.notice()).isEmpty();
        assertThat(c.workAuth()).isEmpty();
        assertThat(c.minYears()).isZero();
        assertThat(c.hasCv()).isEmpty();
        assertThat(c.skillA()).isEmpty();
    }

    @Test
    void valuesAreTrimmedAndSkillsSplit() {
        var c = new CandidatePoolFilter("  jane ", " Pretoria ", "Gauteng", "ONE_MONTH", "SA_CITIZEN", 3, true, "Excel, SQL").cleaned();
        assertThat(c.search()).isEqualTo("jane");
        assertThat(c.city()).isEqualTo("Pretoria");
        assertThat(c.minYears()).isEqualTo(3);
        assertThat(c.hasCv()).isEqualTo("YES");
        assertThat(c.skillA()).isEqualTo("Excel");
        assertThat(c.skillB()).isEqualTo("SQL");
        assertThat(c.skillC()).isEmpty();
    }

    @Test
    void onlyThreeSkillsAreUsed() {
        var c = new CandidatePoolFilter(null, null, null, null, null, null, false, "a, b, c, d, e").cleaned();
        assertThat(c.skillC()).isEqualTo("c");
    }

    @Test
    void valuesNotOnTheListsAreRefused() {
        assertThatThrownBy(() -> new CandidatePoolFilter(null, null, null, "SOON", null, null, false, null).cleaned())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CandidatePoolFilter(null, null, null, null, "MAYBE", null, false, null).cleaned())
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new CandidatePoolFilter(null, null, null, null, null, 99, false, null).cleaned())
                .isInstanceOf(IllegalArgumentException.class);
    }
}
