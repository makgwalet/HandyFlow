package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.access.SystemRoles;
import za.co.handyflow.platform.identity.domain.model.Permission;
import za.co.handyflow.platform.identity.domain.model.Role;
import za.co.handyflow.platform.identity.domain.repository.RoleRepository;
import za.co.handyflow.platform.identity.domain.repository.UserInvitationRepository;
import za.co.handyflow.platform.identity.domain.repository.UserRepository;
import za.co.handyflow.platform.identity.dto.request.CloneRoleRequest;
import za.co.handyflow.platform.identity.dto.request.UpdateRoleRequest;
import za.co.handyflow.platform.identity.dto.response.RoleResponse;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Renaming, cloning and deleting a company's roles. Starting roles are ordinary roles, so they go through here like any other.
 * The roles HandyFlow makes (Owner, Administrator) can be none of these, only copied. Nobody is given a role by any of it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RoleAdminService {

    private final RoleRepository roleRepository;
    private final UserRepository userRepository;
    private final UserInvitationRepository invitationRepository;
    private final AccessAuditService auditService;

    @Transactional
    public RoleResponse update(TenantId tenantId, UUID roleId, UpdateRoleRequest req) {
        Role role = find(tenantId, roleId);
        requireOwn(role, "The " + role.getName() + " role cannot be renamed.");
        String problem = RoleTemplateRules.nameProblem(req.name());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "ROLE_NAME_INVALID");
        String name = RoleTemplateRules.normalise(req.name());
        if (!name.equals(role.getName()) && roleRepository.existsByNameAndTenantId(name, tenantId)) {
            throw new HandyFlowException("A role named '" + name + "' already exists.", HttpStatus.CONFLICT, "ROLE_NAME_TAKEN");
        }
        String before = role.getName();
        role.rename(name, blankToNull(req.description()));
        roleRepository.save(role);
        auditService.record(tenantId, "ROLE_UPDATED", "ROLE", role.getId(), name, Map.of("name", before), Map.of("name", name));
        return view(tenantId, role);
    }

    /** A new role with the same permissions. The caller must hold every permission being copied, as when creating a role by hand. */
    @Transactional
    public RoleResponse clone(TenantId tenantId, UUID roleId, CloneRoleRequest req) {
        Role source = find(tenantId, roleId);
        Set<String> permissions = names(source);
        GrantCeiling.assertWithin(GrantCeiling.callerAuthorities(), permissions, "clone this role");

        String name;
        if (req == null || req.name() == null || req.name().isBlank()) {
            Set<String> taken = roleRepository.findByTenantId(tenantId).stream().map(Role::getName).collect(Collectors.toSet());
            name = RoleTemplateRules.copyName(source.getName(), taken);
        } else {
            String problem = RoleTemplateRules.nameProblem(req.name());
            if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "ROLE_NAME_INVALID");
            name = RoleTemplateRules.normalise(req.name());
            if (roleRepository.existsByNameAndTenantId(name, tenantId)) {
                throw new HandyFlowException("A role named '" + name + "' already exists.", HttpStatus.CONFLICT, "ROLE_NAME_TAKEN");
            }
        }
        String description = req != null && req.description() != null && !req.description().isBlank() ? req.description().trim() : source.getDescription();
        Role copy = Role.create(tenantId, name, description);
        source.getPermissions().forEach(copy::addPermission);
        roleRepository.save(copy);
        auditService.record(tenantId, "ROLE_CLONED", "ROLE", copy.getId(), name, Map.of("from", source.getName()), Map.of("permissions", permissions));
        return view(tenantId, copy);
    }

    /** Only a role nobody holds and no invitation names can be deleted. */
    @Transactional
    public void delete(TenantId tenantId, UUID roleId) {
        Role role = find(tenantId, roleId);
        if (SystemRoles.fixed(role.getSystemKey())) throw new HandyFlowException("The " + role.getName() + " role cannot be deleted.", HttpStatus.FORBIDDEN, "ROLE_IS_SYSTEM");
        int holders = userRepository.countByTenantIdAndRoleName(tenantId, role.getName());
        if (holders > 0) {
            throw new HandyFlowException("This role is held by " + holders + " user" + (holders == 1 ? "" : "s")
                    + ". Move them to another role first.", HttpStatus.CONFLICT, "ROLE_IN_USE");
        }
        if (invitationRepository.existsByRoleId(roleId)) {
            throw new HandyFlowException("This role has been used for invitations, which are kept as a record, so it cannot be deleted. "
                    + "Remove its permissions or rename it instead.", HttpStatus.CONFLICT, "ROLE_HAS_INVITATIONS");
        }
        Set<String> permissions = names(role);
        roleRepository.delete(role);
        auditService.record(tenantId, "ROLE_DELETED", "ROLE", roleId, role.getName(), Map.of("permissions", permissions), null);
        log.info("Deleted role={} in tenant={}", roleId, tenantId);
    }

    private Role find(TenantId tenantId, UUID roleId) {
        return roleRepository.findByIdAndTenantId(roleId, tenantId).orElseThrow(() -> new ResourceNotFoundException("Role", roleId.toString()));
    }

    private static void requireOwn(Role role, String message) {
        if (role.getSystemKey() != null) throw new HandyFlowException(message, HttpStatus.FORBIDDEN, "ROLE_IS_SYSTEM");
    }

    private RoleResponse view(TenantId tenantId, Role r) {
        return new RoleResponse(r.getId(), r.getName(), r.getDescription(), names(r), userRepository.countByTenantIdAndRoleName(tenantId, r.getName()), r.getSystemKey(), r.getModuleKey());
    }

    private static Set<String> names(Role r) {
        return r.getPermissions().stream().map(Permission::getName).collect(Collectors.toCollection(TreeSet::new));
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
