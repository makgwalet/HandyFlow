package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.domain.model.HrEmployeePortalAccessGrant;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeePortalAccessGrantRepository;
import za.co.handyflow.platform.hr.domain.repository.HrEmployeeRepository;
import za.co.handyflow.platform.hr.dto.HrPortalAuthResponse;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.PortalAccounts;
import za.co.handyflow.platform.shared.PortalJwtService;
import za.co.handyflow.platform.shared.PortalUser;
import za.co.handyflow.platform.shared.PortalUserRepository;
import za.co.handyflow.platform.shared.TenantSession;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/**
 * FIX: backlog 3.4. registerViaInvite()/login() are a direct structural
 * mirror of the confirmed-real
 * accountant.AccountantPortalAuthService / auditor.AuditorPortalAuthService
 * pattern — same shared.PortalUser/PortalJwtService/PortalUserRepository
 * usage, same invite-token validation shape, same "reject rather than
 * silently create a second identity" handling for an email that already
 * has a PortalUser. Deliberately a local HrPortalAuthResponse DTO (not a
 * shared one), same reasoning as every other portal auth service's own
 * local response type.
 * <p>
 * createInvite() is the half every other portal auth service also has in
 * some form (an admin/staff action that creates the PENDING grant an
 * employee later accepts) — here it's the "HR invites an employee to
 * self-service" action, gated separately at the controller
 * (HR_MANAGE), not something a portal user can call on themselves.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HrEmployeePortalAuthService {

    private final PortalUserRepository portalUserRepo;
    private final HrEmployeePortalAccessGrantRepository grantRepo;
    private final HrEmployeeRepository employeeRepo;
    private final PasswordEncoder passwordEncoder;
    private final PortalJwtService portalJwtService;
    private final EmailService emailService;
    private final LetterContext letters;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    // ── Admin side: HR invites an employee ──────────────────────────────────

    @Transactional
    public void createInvite(TenantId tenantId, UUID employeeId, String inviteEmailOverride, UUID invitedBy) {
        HrEmployee emp = employeeRepo.findActiveById(tenantId, employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee", employeeId.toString()));

        String inviteEmail = inviteEmailOverride != null && !inviteEmailOverride.isBlank()
                ? inviteEmailOverride
                : emp.getEmail();

        if (inviteEmail == null || inviteEmail.isBlank()) {
            throw new HandyFlowException(
                    "This employee has no email on file — provide an inviteEmail to send the portal invite to",
                    HttpStatus.BAD_REQUEST, "NO_EMAIL");
        }

        // One live access for each employee. A waiting invite is replaced, so that only the last link works.
        for (HrEmployeePortalAccessGrant g : grantRepo.findByTenantAndEmployee(tenantId.getValue(), employeeId)) {
            if ("ACTIVE".equals(g.getStatus())) {
                throw new HandyFlowException(emp.getFirstName() + " already uses the employee portal, with " + g.getInviteEmail(), HttpStatus.CONFLICT, "ALREADY_ACTIVE");
            }
            if ("PENDING".equals(g.getStatus())) {
                g.revoke(invitedBy);
                grantRepo.save(g);
            }
        }

        HrEmployeePortalAccessGrant grant = HrEmployeePortalAccessGrant.createInvite(
                tenantId.getValue(), employeeId, inviteEmail, invitedBy);
        grantRepo.save(grant);

        String link = frontendUrl + "/hr-portal/register?token=" + grant.getInviteToken();
        try {
            emailService.send(inviteEmail, "Your payslips and leave at " + letters.companyName(tenantId),
                    EmailTemplates.employeePortalInvite(emp.getFirstName(), letters.companyName(tenantId), link));
        } catch (Exception e) {
            // Same principle as every other notification hookup in this
            // codebase: the grant is already saved — an email failure here
            // must not undo it. HR can re-check via the grant list and
            // resend if needed.
            log.warn("[HrPortal] Invite email failed for employee={} tenant={}: {}",
                    employeeId, tenantId, e.getMessage());
        }

        log.info("[HrPortal] Portal invite created for employee={} tenant={}", employeeId, tenantId);
    }

    // ── Portal user side: register / login ───────────────────────────────────

    @Transactional
    public HrPortalAuthResponse registerViaInvite(String inviteToken, String password, String fullName) {
        HrEmployeePortalAccessGrant grant = TenantSession.enter(grantRepo.findByInviteToken(inviteToken)
                .orElseThrow(() -> new HandyFlowException(
                        "This invite link is invalid", HttpStatus.BAD_REQUEST, "INVALID_INVITE")), HrEmployeePortalAccessGrant::getTenantId);

        if (!grant.isInviteValid()) {
            throw new HandyFlowException(
                    "This invite link has expired or has already been used",
                    HttpStatus.BAD_REQUEST, "INVITE_EXPIRED");
        }

        PortalUser user = PortalAccounts.forInvite(portalUserRepo, passwordEncoder, grant.getInviteEmail(), password, fullName);

        grant.acceptInvite(user.getId());
        grantRepo.save(grant);

        String token = portalJwtService.generateToken(user.getId(), user.getEmail());
        log.info("[HrPortal] Employee portal user registered via invite: {}", user.getEmail());
        return new HrPortalAuthResponse(token, user.getId(), user.getEmail(), user.getFullName());
    }

    @Transactional
    public HrPortalAuthResponse login(String email, String password) {
        PortalUser user = PortalAccounts.signIn(portalUserRepo, passwordEncoder, email, password);

        user.recordLogin();
        portalUserRepo.save(user);

        String token = portalJwtService.generateToken(user.getId(), user.getEmail());
        log.info("[HrPortal] Employee portal login: {}", user.getEmail());
        return new HrPortalAuthResponse(token, user.getId(), user.getEmail(), user.getFullName());
    }
}