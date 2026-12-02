package za.co.handyflow.platform.admin.application.internal;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PlatformInboxRulesTest {

    @Test
    void onlySupportRolesMaySupport() {
        assertThat(PlatformInboxRules.roleMaySupport("SUPERADMIN")).isTrue();
        assertThat(PlatformInboxRules.roleMaySupport("SUPPORT")).isTrue();
        assertThat(PlatformInboxRules.roleMaySupport("FINANCE")).isFalse();
        assertThat(PlatformInboxRules.roleMaySupport("READ_ONLY")).isFalse();
        assertThat(PlatformInboxRules.roleMaySupport(null)).isFalse();
    }

    @Test
    void onlySuperadminManagesGrants() {
        assertThat(PlatformInboxRules.mayManageGrants("SUPERADMIN")).isTrue();
        assertThat(PlatformInboxRules.mayManageGrants("SUPPORT")).isFalse();
    }

    @Test
    void reasonNeedsRealWords() {
        assertThat(PlatformInboxRules.cleanReason(null)).isNull();
        assertThat(PlatformInboxRules.cleanReason("  short ")).isNull();
        assertThat(PlatformInboxRules.cleanReason("  Customer asked us to check the invoice  ")).isEqualTo("Customer asked us to check the invoice");
        assertThat(PlatformInboxRules.cleanReason("x".repeat(5000))).hasSize(PlatformInboxRules.MAX_REASON);
    }

    @Test
    void escalationLevels() {
        assertThat(PlatformInboxRules.cleanEscalationLevel(" tier2 ")).isEqualTo("TIER2");
        assertThat(PlatformInboxRules.cleanEscalationLevel("ENGINEERING")).isEqualTo("ENGINEERING");
        assertThat(PlatformInboxRules.cleanEscalationLevel("NONE")).isNull();
        assertThat(PlatformInboxRules.cleanEscalationLevel(null)).isNull();
    }

    @Test
    void assignedFilter() {
        UUID id = UUID.randomUUID();
        assertThat(PlatformInboxRules.assignedFilter("ME")).isEqualTo("me");
        assertThat(PlatformInboxRules.assignedFilter("unassigned")).isEqualTo("unassigned");
        assertThat(PlatformInboxRules.assignedFilter(id.toString())).isEqualTo(id.toString());
        assertThat(PlatformInboxRules.assignedFilter("bob")).isNull();
        assertThat(PlatformInboxRules.assignedFilter(" ")).isNull();
    }

    @Test
    void noteLimits() {
        assertThat(PlatformInboxRules.cleanNote("  hi ")).isEqualTo("hi");
        assertThat(PlatformInboxRules.cleanNote("   ")).isNull();
        assertThat(PlatformInboxRules.cleanNote("x".repeat(PlatformInboxRules.MAX_NOTE + 1))).isNull();
    }
}
