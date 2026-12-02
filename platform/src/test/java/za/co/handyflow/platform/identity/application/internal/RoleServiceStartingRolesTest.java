package za.co.handyflow.platform.identity.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import za.co.handyflow.platform.identity.domain.model.Permission;
import za.co.handyflow.platform.identity.domain.model.Role;
import za.co.handyflow.platform.identity.domain.repository.PermissionRepository;
import za.co.handyflow.platform.identity.domain.repository.RoleRepository;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RoleServiceStartingRolesTest {

    @Mock private RoleRepository roleRepository;
    @Mock private PermissionRepository permissionRepository;
    @Mock private JdbcTemplate jdbc;

    private static final TenantId MINE = TenantId.of(UUID.randomUUID());

    @SuppressWarnings("unchecked")
    private RoleService service(boolean seeded, boolean nameTaken) {
        // The template list is read through a row mapper; stand in for it by feeding the mapper a row of real values.
        lenient().when(jdbc.query(anyString(), any(RowMapper.class))).thenAnswer(i -> {
            RowMapper<Object> m = i.getArgument(1);
            java.sql.ResultSet rs = org.mockito.Mockito.mock(java.sql.ResultSet.class);
            lenient().when(rs.getString(1)).thenReturn("creative.producer");
            lenient().when(rs.getString(2)).thenReturn("PRODUCER");
            lenient().when(rs.getString(3)).thenReturn("Starting role");
            return List.of(m.mapRow(rs, 0));
        });
        lenient().when(jdbc.queryForObject(anyString(), eq(Boolean.class), any(), any())).thenReturn(seeded);
        lenient().when(jdbc.queryForList(anyString(), eq(String.class), any(Object.class))).thenReturn(List.of("CREATIVE_READ", "CREATIVE_MANAGE", "NOT_THERE"));
        lenient().when(roleRepository.existsByNameAndTenantId("PRODUCER", MINE)).thenReturn(nameTaken);
        lenient().when(permissionRepository.findByNameIn(any())).thenAnswer(i -> {
            Set<String> asked = i.getArgument(0);
            return asked.stream().filter(n -> !n.equals("NOT_THERE")).map(n -> Permission.of(n, n)).collect(Collectors.toList());
        });
        lenient().when(roleRepository.save(any(Role.class))).thenAnswer(i -> i.getArgument(0));
        return new RoleService(roleRepository, permissionRepository, jdbc);
    }

    @Test @DisplayName("a company with no PRODUCER role gets one with the template's permissions that exist; it is recorded and nobody is given it")
    void createsRole() {
        List<Role> created = service(false, false).seedStartingRoles(MINE);

        assertThat(created).hasSize(1);
        assertThat(created.get(0).getName()).isEqualTo("PRODUCER");
        assertThat(created.get(0).getPermissions()).extracting(Permission::getName).containsExactlyInAnyOrder("CREATIVE_READ", "CREATIVE_MANAGE");
        ArgumentCaptor<Object> args = ArgumentCaptor.forClass(Object.class);
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("tenant_role_template_seeds"), args.capture(), args.capture(), args.capture(), args.capture());
        assertThat(args.getAllValues()).contains("creative.producer", "CREATED");
    }

    @Test @DisplayName("a company already offered the template is left alone, even if it deleted the role")
    void notRepeated() {
        List<Role> created = service(true, false).seedStartingRoles(MINE);

        assertThat(created).isEmpty();
        verify(roleRepository, never()).save(any());
        verify(jdbc, never()).update(anyString(), any(), any(), any(), any());
    }

    @Test @DisplayName("a role of the same name that the company already has is not touched; the offer is recorded")
    void existingRoleKept() {
        List<Role> created = service(false, true).seedStartingRoles(MINE);

        assertThat(created).isEmpty();
        verify(roleRepository, never()).save(any());
        ArgumentCaptor<Object> args = ArgumentCaptor.forClass(Object.class);
        verify(jdbc).update(org.mockito.ArgumentMatchers.contains("tenant_role_template_seeds"), args.capture(), args.capture(), args.capture(), args.capture());
        assertThat(args.getAllValues()).contains("NAME_TAKEN");
    }
}
