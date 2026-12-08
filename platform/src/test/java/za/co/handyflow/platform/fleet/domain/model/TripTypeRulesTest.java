package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.BusinessException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TripTypeRulesTest {

    @Test
    void acceptsTheThreeTypesInAnyCase() {
        assertThat(TripTypeRules.require("business")).isEqualTo("BUSINESS");
        assertThat(TripTypeRules.require(" Private ")).isEqualTo("PRIVATE");
        assertThat(TripTypeRules.require("COMMUTE")).isEqualTo("COMMUTE");
    }

    @Test
    void blankOrUnknownIsRefused() {
        assertThatThrownBy(() -> TripTypeRules.require(null)).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> TripTypeRules.require("  ")).isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> TripTypeRules.require("HOLIDAY")).isInstanceOf(BusinessException.class);
    }

    @Test
    void onlyBusinessIsBusiness() {
        assertThat(TripTypeRules.isBusiness("BUSINESS")).isTrue();
        assertThat(TripTypeRules.isBusiness("COMMUTE")).isFalse();
        assertThat(TripTypeRules.isBusiness(null)).isFalse();
    }
}
