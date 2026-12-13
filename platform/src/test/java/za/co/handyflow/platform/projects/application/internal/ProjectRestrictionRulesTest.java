package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ProjectRestrictionRulesTest {
    @Test void aTenantChoiceWinsEitherWay() {
        assertFalse(ProjectRestrictionRules.resolve(Boolean.FALSE, true));
        assertTrue(ProjectRestrictionRules.resolve(Boolean.TRUE, false));
    }

    @Test void aTenantWithNoChoiceGetsTheDefault() {
        assertTrue(ProjectRestrictionRules.resolve(null, true));
        assertFalse(ProjectRestrictionRules.resolve(null, false));
    }
}
