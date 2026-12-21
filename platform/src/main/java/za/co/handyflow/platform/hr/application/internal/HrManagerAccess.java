package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.shared.TenantContext;

import java.util.UUID;

/**
 * Used in {@code @PreAuthorize} as {@code @hrManagerAccess.isManager(authentication)}: true for a signed-in person who is linked to an employee
 * record that has someone reporting to them. It only lets the person reach the endpoint; what they see is limited to their own reports
 * by the service behind it.
 */
@Component("hrManagerAccess")
@RequiredArgsConstructor
public class HrManagerAccess {

    private final HrEmployeeRepository employeeRepo;

    public boolean isManager(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) return false;
        UUID user;
        try { user = UUID.fromString(authentication.getName()); } catch (IllegalArgumentException e) { return false; }
        var tenant = TenantContext.getTenantIdAsObject();
        return employeeRepo.findByUserId(tenant, user)
                .map(me -> employeeRepo.findNotTerminated(tenant).stream().anyMatch(e -> me.getId().equals(e.getManagerId())))
                .orElse(false);
    }
}
