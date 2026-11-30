package za.co.handyflow.platform.catalogue.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.catalogue.domain.model.EntitlementRules.Feature;
import za.co.handyflow.platform.catalogue.domain.model.EntitlementRules.Mode;
import za.co.handyflow.platform.catalogue.domain.model.EntitlementRules.Tier;

class EntitlementRulesTest {

    @Test
    void noTierOrAnUnknownCodeMeansUnlimited() {
        assertThat(EntitlementRules.tier(null)).isEqualTo(Tier.UNTIERED);
        assertThat(EntitlementRules.tier(" ")).isEqualTo(Tier.UNTIERED);
        assertThat(EntitlementRules.tier("platinum")).isEqualTo(Tier.UNTIERED);
        assertThat(EntitlementRules.tier("growth")).isEqualTo(Tier.GROWTH);
        assertThat(EntitlementRules.skuProblem(Tier.UNTIERED, 1_000_000, 5)).isNull();
        assertThat(EntitlementRules.featureProblem(Tier.UNTIERED, Feature.CHANNELS)).isNull();
    }

    @Test
    void theItemCapStopsTheItemThatWouldPassIt() {
        assertThat(EntitlementRules.skuProblem(Tier.CORE, 499, 1)).isNull();
        assertThat(EntitlementRules.skuProblem(Tier.CORE, 500, 1)).contains("Core plan allows 500").contains("you have 500");
        assertThat(EntitlementRules.skuProblem(Tier.CORE, 495, 6)).contains("6 more won't fit");
        assertThat(EntitlementRules.skuProblem(Tier.CORE, 500, 0)).isNull();
        assertThat(EntitlementRules.skuProblem(Tier.GROWTH, 4_999, 1)).isNull();
        assertThat(EntitlementRules.skuProblem(Tier.GROWTH, 5_000, 1)).isNotNull();
    }

    @Test
    void featuresFollowTheTierTable() {
        assertThat(EntitlementRules.allows(Tier.CORE, Feature.VARIANTS)).isFalse();
        assertThat(EntitlementRules.allows(Tier.GROWTH, Feature.VARIANTS)).isTrue();
        assertThat(EntitlementRules.allows(Tier.GROWTH, Feature.CHANNELS)).isFalse();
        assertThat(EntitlementRules.allows(Tier.BUSINESS, Feature.CHANNELS)).isTrue();
        assertThat(EntitlementRules.featureProblem(Tier.CORE, Feature.DOCUMENTS)).contains("not included in the Core plan");
        for (Feature f : Feature.values()) assertThat(EntitlementRules.allows(Tier.ENTERPRISE, f)).isTrue();
    }

    @Test
    void priceListsAndChannelsHaveTheirOwnCaps() {
        assertThat(EntitlementRules.priceListProblem(Tier.CORE, 1)).contains("1 price list.");
        assertThat(EntitlementRules.priceListProblem(Tier.GROWTH, 2)).isNull();
        assertThat(EntitlementRules.priceListProblem(Tier.GROWTH, 3)).contains("3 price lists");
        assertThat(EntitlementRules.priceListProblem(Tier.BUSINESS, 50)).isNull();
        assertThat(EntitlementRules.channelProblem(Tier.GROWTH, 0)).contains("not included");
        assertThat(EntitlementRules.channelProblem(Tier.BUSINESS, 1)).isNull();
        assertThat(EntitlementRules.channelProblem(Tier.BUSINESS, 2)).contains("2 channels");
    }

    @Test
    void modeDefaultsToOff() {
        assertThat(Mode.of(null)).isEqualTo(Mode.OFF);
        assertThat(Mode.of("")).isEqualTo(Mode.OFF);
        assertThat(Mode.of("nonsense")).isEqualTo(Mode.OFF);
        assertThat(Mode.of("Report")).isEqualTo(Mode.REPORT);
        assertThat(Mode.of("enforce")).isEqualTo(Mode.ENFORCE);
    }
}
