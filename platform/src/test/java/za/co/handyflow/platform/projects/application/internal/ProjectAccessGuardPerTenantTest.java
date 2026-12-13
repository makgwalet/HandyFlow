package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import za.co.handyflow.platform.projects.domain.repository.ProjectMemberRepository;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** The restriction is a company choice: one company's setting must not leak into another's. */
@ExtendWith(MockitoExtension.class)
class ProjectAccessGuardPerTenantTest {

    @Mock ProjectMemberRepository memberRepo;
    @Mock ProjectRestrictionLookup lookup;

    UUID restrictedTenant = UUID.randomUUID(), openTenant = UUID.randomUUID(), user = UUID.randomUUID(), project = UUID.randomUUID();

    @Test
    void aNonMemberIsLockedOutOfARestrictedCompanyButNotAnOpenOne() {
        when(lookup.restricted(restrictedTenant)).thenReturn(true);
        when(lookup.restricted(openTenant)).thenReturn(false);
        when(memberRepo.findByProjectAndUser(restrictedTenant, project, user)).thenReturn(Optional.empty());
        ProjectAccessGuard g = new ProjectAccessGuard(memberRepo, lookup);

        assertFalse(g.accessFor(restrictedTenant, user, project, false).view());
        assertTrue(g.accessFor(openTenant, user, project, false).view());
    }

    @Test
    void aCompanyAdminAlwaysGetsIn() {
        when(lookup.restricted(restrictedTenant)).thenReturn(true);
        ProjectAccessGuard g = new ProjectAccessGuard(memberRepo, lookup);
        assertTrue(g.accessFor(restrictedTenant, user, project, true).view());
    }
}
