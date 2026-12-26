package za.co.handyflow.platform.identity.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RoleTemplateRulesTest {

    @Test @DisplayName("a company is offered a starting role once: a deleted or renamed one is never put back")
    void decide() {
        assertThat(RoleTemplateRules.decide(false, false)).isEqualTo(RoleTemplateRules.Action.CREATE);
        assertThat(RoleTemplateRules.decide(true, false)).isEqualTo(RoleTemplateRules.Action.ALREADY_SEEDED);
        assertThat(RoleTemplateRules.decide(true, true)).isEqualTo(RoleTemplateRules.Action.ALREADY_SEEDED);
        assertThat(RoleTemplateRules.decide(false, true)).isEqualTo(RoleTemplateRules.Action.NAME_TAKEN);
    }

    @Test @DisplayName("names are kept in capitals with single spaces")
    void normalise() {
        assertThat(RoleTemplateRules.normalise("  client   service ")).isEqualTo("CLIENT SERVICE");
        assertThat(RoleTemplateRules.normalise("   ")).isNull();
        assertThat(RoleTemplateRules.normalise(null)).isNull();
    }

    @Test @DisplayName("blank, too long and ADMIN names are refused")
    void nameProblems() {
        assertThat(RoleTemplateRules.nameProblem("Producer")).isNull();
        assertThat(RoleTemplateRules.nameProblem(" ")).contains("name");
        assertThat(RoleTemplateRules.nameProblem("x".repeat(101))).contains("100");
        for (String taken : new String[]{"admin", "Owner", " administrator "}) assertThat(RoleTemplateRules.nameProblem(taken)).contains("reserved");
    }

    @Test @DisplayName("a copy is named COPY, then COPY 2, skipping names taken")
    void copyName() {
        assertThat(RoleTemplateRules.copyName("PRODUCER", Set.of("PRODUCER"))).isEqualTo("PRODUCER COPY");
        assertThat(RoleTemplateRules.copyName("PRODUCER", Set.of("PRODUCER COPY"))).isEqualTo("PRODUCER COPY 2");
        assertThat(RoleTemplateRules.copyName("PRODUCER", Set.of("PRODUCER COPY", "PRODUCER COPY 2"))).isEqualTo("PRODUCER COPY 3");
        assertThat(RoleTemplateRules.copyName("x".repeat(100), Set.of()).length()).isLessThanOrEqualTo(100);
    }
}
