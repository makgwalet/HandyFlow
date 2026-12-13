package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.projects.domain.enums.ProjectStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

import static org.junit.jupiter.api.Assertions.*;

class ProjectEditRulesTest {

    @Test void planningDataFreezesFromCompleted() {
        assertTrue(ProjectEditRules.planningOpen(ProjectStatus.ACTIVE));
        assertFalse(ProjectEditRules.planningOpen(ProjectStatus.COMPLETED));
        assertFalse(ProjectEditRules.planningOpen(ProjectStatus.CLOSED));
        assertFalse(ProjectEditRules.planningOpen(ProjectStatus.CANCELLED));
    }

    @Test void siteRecordsStayOpenForSnaggingAfterCompletionButNotAfterClose() {
        assertTrue(ProjectEditRules.siteRecordsOpen(ProjectStatus.ACTIVE));
        assertTrue(ProjectEditRules.siteRecordsOpen(ProjectStatus.COMPLETED));
        assertFalse(ProjectEditRules.siteRecordsOpen(ProjectStatus.CLOSED));
        assertFalse(ProjectEditRules.siteRecordsOpen(ProjectStatus.CANCELLED));
    }

    @Test void theRefusalIsAConflictWithAClearCode() {
        HandyFlowException e = assertThrows(HandyFlowException.class, () -> ProjectEditRules.requireSiteRecordsOpen(ProjectStatus.CLOSED));
        assertEquals("PROJECT_NOT_EDITABLE", e.getErrorCode());
    }
}
