package za.co.handyflow.platform.fleet.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.fleet.domain.model.FleetEntitlementRules.Feature;
import za.co.handyflow.platform.fleet.domain.model.FleetEntitlementRules.Level;
import za.co.handyflow.platform.fleet.domain.model.FleetEntitlementRules.Mode;
import za.co.handyflow.platform.fleet.domain.model.FleetEntitlementRules.Tier;

import static org.assertj.core.api.Assertions.assertThat;

class FleetEntitlementRulesTest {

    @Test
    void noTierMeansUnlimited() {
        assertThat(FleetEntitlementRules.tier(null)).isEqualTo(Tier.UNTIERED);
        assertThat(FleetEntitlementRules.tier(" ")).isEqualTo(Tier.UNTIERED);
        assertThat(FleetEntitlementRules.tier("nonsense")).isEqualTo(Tier.UNTIERED);
        assertThat(FleetEntitlementRules.tier("starter")).isEqualTo(Tier.STARTER);
        assertThat(FleetEntitlementRules.vehicleProblem(Tier.UNTIERED, 10_000, 5)).isNull();
    }

    @Test
    void starterAllowsFifteenPoweredVehicles() {
        assertThat(FleetEntitlementRules.vehicleProblem(Tier.STARTER, 14, 1)).isNull();
        assertThat(FleetEntitlementRules.vehicleProblem(Tier.STARTER, 15, 1)).contains("15 active vehicles").contains("not affected");
        assertThat(FleetEntitlementRules.vehicleProblem(Tier.STARTER, 10, 6)).contains("6 more won't fit");
        assertThat(FleetEntitlementRules.vehicleProblem(Tier.STARTER, 15, 0)).isNull();
        assertThat(FleetEntitlementRules.vehicleProblem(Tier.PROFESSIONAL, 400, 1)).isNull();
    }

    @Test
    void meterLevelsFollowEightyNinetyAndFull() {
        assertThat(FleetEntitlementRules.level(Tier.STARTER, 11)).isEqualTo(Level.OK);
        assertThat(FleetEntitlementRules.level(Tier.STARTER, 12)).isEqualTo(Level.NOTICE);   // 80%
        assertThat(FleetEntitlementRules.level(Tier.STARTER, 13)).isEqualTo(Level.NOTICE);
        assertThat(FleetEntitlementRules.level(Tier.STARTER, 14)).isEqualTo(Level.WARNING);  // 93%
        assertThat(FleetEntitlementRules.level(Tier.STARTER, 15)).isEqualTo(Level.AT_LIMIT);
        assertThat(FleetEntitlementRules.level(Tier.STARTER, 22)).isEqualTo(Level.AT_LIMIT);
        assertThat(FleetEntitlementRules.level(Tier.ENTERPRISE, 5000)).isEqualTo(Level.UNLIMITED);
        assertThat(FleetEntitlementRules.levelMessage(Tier.STARTER, 5)).isNull();
        assertThat(FleetEntitlementRules.levelMessage(Tier.STARTER, 15)).contains("cannot add another");
    }

    @Test
    void featuresFollowThePlan() {
        assertThat(FleetEntitlementRules.allows(Tier.STARTER, Feature.FINES, false)).isFalse();
        assertThat(FleetEntitlementRules.allows(Tier.PROFESSIONAL, Feature.FINES, false)).isTrue();
        assertThat(FleetEntitlementRules.allows(Tier.PROFESSIONAL, Feature.TYRES_BATTERIES, false)).isTrue();
        assertThat(FleetEntitlementRules.allows(Tier.STARTER, Feature.TYRES_BATTERIES, false)).isFalse();
        assertThat(FleetEntitlementRules.allows(Tier.ENTERPRISE, Feature.TELEMATICS, false)).isTrue();
        assertThat(FleetEntitlementRules.allows(Tier.UNTIERED, Feature.FINES, false)).isTrue();
    }

    @Test
    void telematicsNeedsTheAddOnBelowEnterprise() {
        assertThat(FleetEntitlementRules.allows(Tier.STARTER, Feature.TELEMATICS, false)).isFalse();
        assertThat(FleetEntitlementRules.allows(Tier.STARTER, Feature.TELEMATICS, true)).isTrue();
        assertThat(FleetEntitlementRules.allows(Tier.PROFESSIONAL, Feature.TELEMATICS, true)).isTrue();
        assertThat(FleetEntitlementRules.featureProblem(Tier.STARTER, Feature.TELEMATICS, false)).contains("tracking add-on");
        assertThat(FleetEntitlementRules.featureProblem(Tier.STARTER, Feature.FINES, false)).contains("Fines and AARTO").contains("Starter plan");
        assertThat(FleetEntitlementRules.featureProblem(Tier.PROFESSIONAL, Feature.FINES, false)).isNull();
        // the add-on never unlocks anything but tracking
        assertThat(FleetEntitlementRules.allows(Tier.STARTER, Feature.FINES, true)).isFalse();
    }

    @Test
    void modeDefaultsToOff() {
        assertThat(Mode.of(null)).isEqualTo(Mode.OFF);
        assertThat(Mode.of("")).isEqualTo(Mode.OFF);
        assertThat(Mode.of("report")).isEqualTo(Mode.REPORT);
        assertThat(Mode.of("ENFORCE")).isEqualTo(Mode.ENFORCE);
        assertThat(Mode.of("on")).isEqualTo(Mode.ENFORCE);
    }
}
