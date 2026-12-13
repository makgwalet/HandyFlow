package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import za.co.handyflow.platform.projects.domain.enums.ProjectMemberRole;
import za.co.handyflow.platform.projects.domain.model.ProjectMember;
import za.co.handyflow.platform.projects.domain.repository.ProjectMemberRepository;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ProjectAccessGuardCostTest {

    UUID tenant = UUID.randomUUID(), user = UUID.randomUUID(), project = UUID.randomUUID();
    ProjectMemberRepository members = mock(ProjectMemberRepository.class);

    private void signIn(String... authorities) {
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("u", "x",
                java.util.Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList()));
        TenantContext.setTenantId(tenant.toString());
        TenantContext.setUserId(user.toString());
    }

    @AfterEach void clear() { SecurityContextHolder.clearContext(); TenantContext.clear(); }

    @Test void openCompanyShowsCostOnlyToThoseWithPmCostRead() {
        ProjectAccessGuard guard = new ProjectAccessGuard(members, false);
        signIn("PM_READ");
        assertFalse(guard.accessFor(tenant, project).cost());
        assertTrue(guard.accessFor(tenant, project).view());
        signIn("PM_READ", "PM_COST_READ");
        assertTrue(guard.accessFor(tenant, project).cost());
        signIn("PM_READ", "PM_ADMIN");
        assertTrue(guard.accessFor(tenant, project).cost());
    }

    @Test void restrictedCompanyNeedsBothTheMemberRoleAndPmCostRead() {
        ProjectAccessGuard guard = new ProjectAccessGuard(members, true);
        ProjectMember m = mock(ProjectMember.class);
        when(m.getRole()).thenReturn(ProjectMemberRole.MANAGER);
        when(members.findByProjectAndUser(tenant, project, user)).thenReturn(Optional.of(m));
        signIn("PM_READ");
        assertFalse(guard.accessFor(tenant, project).cost());
        signIn("PM_READ", "PM_COST_READ");
        assertTrue(guard.accessFor(tenant, project).cost());
        ProjectMember viewer = mock(ProjectMember.class);
        when(viewer.getRole()).thenReturn(ProjectMemberRole.VIEWER);
        when(members.findByProjectAndUser(tenant, project, user)).thenReturn(Optional.of(viewer));
        assertFalse(guard.accessFor(tenant, project).cost());
    }

    @Test void nobodySignedInKeepsTheOldBehaviour() {
        assertTrue(new ProjectAccessGuard(members, false).accessFor(tenant, user, project, false).cost());
    }
}
