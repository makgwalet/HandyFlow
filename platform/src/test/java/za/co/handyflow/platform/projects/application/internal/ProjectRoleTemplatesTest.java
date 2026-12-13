package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ProjectRoleTemplatesTest {
    @Test
    void everyTemplateCanReadProjects() {
        for (var t : ProjectRoleTemplates.list()) assertTrue(t.permissions().contains("PM_READ"), t.key());
    }

    @Test
    void siteAndViewerRolesNeverSeeMoney() {
        for (var t : ProjectRoleTemplates.list())
            if (t.key().equals("SITE_SUPERVISOR") || t.key().equals("PROJECT_VIEWER")) assertFalse(t.permissions().contains("PM_COST_READ"), t.key());
    }

    @Test
    void noTemplateMixesEnteringAndApprovingExceptTheAdmin() {
        for (var t : ProjectRoleTemplates.list())
            if (!t.key().equals("PROJECT_ADMIN")) assertTrue(ProjectRoleTemplates.conflictsIn(t.permissions()).isEmpty(), t.key());
        assertEquals(1, ProjectRoleTemplates.conflictsIn(Set.of("PM_WRITE", "PM_APPROVE")).size());
    }

    @Test
    void keysAreUniqueAndOnlyUseProjectsPermissions() {
        var keys = ProjectRoleTemplates.list().stream().map(ProjectRoleTemplates.Template::key).toList();
        assertEquals(keys.size(), Set.copyOf(keys).size());
        for (var t : ProjectRoleTemplates.list()) for (String p : t.permissions()) assertTrue(p.startsWith("PM_"), p);
    }
}
