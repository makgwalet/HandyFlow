package za.co.handyflow.platform.identity.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import za.co.handyflow.platform.identity.domain.model.Permission;
import za.co.handyflow.platform.identity.domain.model.Role;
import za.co.handyflow.platform.identity.domain.repository.RoleRepository;
import za.co.handyflow.platform.identity.domain.repository.UserInvitationRepository;
import za.co.handyflow.platform.identity.domain.repository.UserRepository;
import za.co.handyflow.platform.identity.dto.request.CloneRoleRequest;
import za.co.handyflow.platform.identity.dto.request.UpdateRoleRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RoleAdminServiceTest {

    @Mock private RoleRepository roleRepository;
    @Mock private UserRepository userRepository;
    @Mock private UserInvitationRepository invitationRepository;
    @Mock private AccessAuditService auditService;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());
    private RoleAdminService service;

    @BeforeEach
    void setUp() {
        service = new RoleAdminService(roleRepository, userRepository, invitationRepository, auditService);
        lenient().when(roleRepository.save(any(Role.class))).thenAnswer(i -> i.getArgument(0));
        lenient().when(roleRepository.findByTenantId(MINE)).thenReturn(List.of());
        lenient().when(userRepository.countByTenantIdAndRoleName(eq(MINE), anyString())).thenReturn(0);
        as("CREATIVE_READ", "CREATIVE_MANAGE", "ROLE_MANAGE");
    }

    @AfterEach
    void clear() { SecurityContextHolder.clearContext(); }

    private static void as(String... authorities) {
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("u", "p", authorities));
    }

    private Role role(String name, String... permissions) {
        Role r = "OWNER".equals(name) ? Role.system(MINE, name, "d") : Role.create(MINE, name, "d");
        for (String p : permissions) r.addPermission(Permission.of(p, p));
        when(roleRepository.findByIdAndTenantId(r.getId(), MINE)).thenReturn(Optional.of(r));
        return r;
    }

    @Test @DisplayName("renaming keeps the permissions and the people in the role; the name goes to capitals")
    void rename() {
        Role r = role("PRODUCER", "CREATIVE_READ");

        var res = service.update(MINE, r.getId(), new UpdateRoleRequest("senior producer", "Leads jobs"));

        assertThat(res.name()).isEqualTo("SENIOR PRODUCER");
        assertThat(res.description()).isEqualTo("Leads jobs");
        assertThat(res.permissions()).containsExactly("CREATIVE_READ");
        verify(auditService).record(eq(MINE), eq("ROLE_UPDATED"), eq("ROLE"), eq(r.getId()), anyString(), any(), any());
    }

    @Test @DisplayName("a name already used by another role is refused; the same name is allowed")
    void renameClash() {
        Role r = role("PRODUCER");
        when(roleRepository.existsByNameAndTenantId("FINANCE", MINE)).thenReturn(true);

        assertThatThrownBy(() -> service.update(MINE, r.getId(), new UpdateRoleRequest("Finance", null)))
                .isInstanceOf(HandyFlowException.class).extracting("errorCode").isEqualTo("ROLE_NAME_TAKEN");
        assertThat(service.update(MINE, r.getId(), new UpdateRoleRequest("Producer", "x")).name()).isEqualTo("PRODUCER");
    }

    @Test @DisplayName("the OWNER role cannot be renamed, deleted or used as a new name")
    void adminProtected() {
        Role admin = role("OWNER", "CREATIVE_READ");
        Role other = role("PRODUCER");

        assertThatThrownBy(() -> service.update(MINE, admin.getId(), new UpdateRoleRequest("Boss", null))).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> service.delete(MINE, admin.getId())).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> service.update(MINE, other.getId(), new UpdateRoleRequest("admin", null))).isInstanceOf(HandyFlowException.class);
        verify(roleRepository, never()).delete(any());
    }

    @Test @DisplayName("cloning copies the permissions under a new name and gives the copy to nobody")
    void clone_() {
        Role r = role("PRODUCER", "CREATIVE_READ", "CREATIVE_MANAGE");

        var res = service.clone(MINE, r.getId(), new CloneRoleRequest(null, null));

        assertThat(res.name()).isEqualTo("PRODUCER COPY");
        assertThat(res.permissions()).containsExactlyInAnyOrder("CREATIVE_READ", "CREATIVE_MANAGE");
        assertThat(res.userCount()).isZero();
        assertThat(res.id()).isNotEqualTo(r.getId());
    }

    @Test @DisplayName("cloning a role that carries access the caller does not hold is refused")
    void cloneCeiling() {
        Role r = role("FINANCE", "CREATIVE_READ", "CREATIVE_FINANCE");

        assertThatThrownBy(() -> service.clone(MINE, r.getId(), new CloneRoleRequest("Finance two", null)))
                .isInstanceOf(HandyFlowException.class).extracting("errorCode").isEqualTo(GrantCeiling.CODE);
        verify(roleRepository, never()).save(any());
    }

    @Test @DisplayName("a role held by a user cannot be deleted")
    void deleteInUse() {
        Role r = role("PRODUCER");
        when(userRepository.countByTenantIdAndRoleName(MINE, "PRODUCER")).thenReturn(2);

        assertThatThrownBy(() -> service.delete(MINE, r.getId()))
                .isInstanceOf(HandyFlowException.class).extracting("errorCode").isEqualTo("ROLE_IN_USE");
        verify(roleRepository, never()).delete(any());
    }

    @Test @DisplayName("a role named by an invitation cannot be deleted")
    void deleteInvited() {
        Role r = role("PRODUCER");
        when(invitationRepository.existsByRoleId(r.getId())).thenReturn(true);

        assertThatThrownBy(() -> service.delete(MINE, r.getId()))
                .isInstanceOf(HandyFlowException.class).extracting("errorCode").isEqualTo("ROLE_HAS_INVITATIONS");
    }

    @Test @DisplayName("an unused role is deleted and audited; a role of another company is not found")
    void delete() {
        Role r = role("PRODUCER", "CREATIVE_READ");

        service.delete(MINE, r.getId());

        verify(roleRepository).delete(r);
        verify(auditService).record(eq(MINE), eq("ROLE_DELETED"), eq("ROLE"), eq(r.getId()), eq("PRODUCER"), any(), any());
        assertThatThrownBy(() -> service.delete(MINE, UUID.randomUUID())).isInstanceOf(ResourceNotFoundException.class);
    }
}
