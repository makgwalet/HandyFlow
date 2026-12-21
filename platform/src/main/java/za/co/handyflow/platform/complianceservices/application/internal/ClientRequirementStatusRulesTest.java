package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.complianceservices.domain.model.ClientTenderRequirement;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ClientRequirementStatusRulesTest {

    @Test
    void knownStatusesPassAndAreNormalised() {
        for (String s : new String[]{"PENDING_REVIEW", "MET", "MISSING", "NOT_APPLICABLE"}) assertThat(ClientRequirementStatusRules.problem(s)).isNull();
        assertThat(ClientRequirementStatusRules.normalise(" met ")).isEqualTo("MET");
    }

    @Test
    void unknownBlankOrNullStatusesAreRefused() {
        for (String s : new String[]{"OK", "", " ", "DONE", "met!", null}) {
            assertThat(ClientRequirementStatusRules.problem(s)).as("status %s", s).isNotNull();
            assertThat(ClientRequirementStatusRules.normalise(s)).isNull();
        }
    }

    @Test
    void entityRefusesAnUnknownStatus() {
        ClientTenderRequirement r = ClientTenderRequirement.create(TenantId.generate(), UUID.randomUUID(), null, "CSD report", "MANUAL", null);
        assertThatThrownBy(() -> r.setStatus("OK", null)).isInstanceOf(IllegalArgumentException.class);
        r.setStatus("MET", null);
        assertThat(r.getStatus()).isEqualTo("MET");
    }
}
