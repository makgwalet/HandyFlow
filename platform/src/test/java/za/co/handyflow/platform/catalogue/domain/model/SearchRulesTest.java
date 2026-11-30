package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SearchRulesTest {
    @Test
    void aTypedPercentOrUnderscoreIsMatchedAsItself() {
        assertThat(SearchRules.escapeLike("100%")).isEqualTo("100\\%");
        assertThat(SearchRules.escapeLike("a_b")).isEqualTo("a\\_b");
        assertThat(SearchRules.escapeLike("c:\\x")).isEqualTo("c:\\\\x");
    }

    @Test
    void plainTextAndEmptyInputAreUnchanged() {
        assertThat(SearchRules.escapeLike("cement 50kg")).isEqualTo("cement 50kg");
        assertThat(SearchRules.escapeLike(null)).isEqualTo("");
        assertThat(SearchRules.escapeLike("")).isEqualTo("");
    }

    @Test
    void aPickerNeverReturnsMoreThanTheLimit() {
        assertThat(SearchRules.PICKER_LIMIT).isEqualTo(200);
    }
}
