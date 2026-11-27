package za.co.handyflow.platform.payrollbureau.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.payrollbureau.domain.model.*;
import za.co.handyflow.platform.payrollbureau.domain.repository.*;
import za.co.handyflow.platform.payrollbureau.domain.rules.SelfServiceRules;
import za.co.handyflow.platform.payrollbureau.dto.PayEmployeeAccessDtos.*;
import za.co.handyflow.platform.shared.*;

import java.time.Instant;
import java.util.*;

/**
 * Who can sign in as an employee. Bureau staff invite an employee by email; the employee follows the link, confirms the last four
 * characters of their ID or passport number, and chooses a password. The email link alone does not get anyone in.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PayEmployeeAccessService {

    private static final String BAD_INVITE = "This invite link is not valid. Ask your employer's payroll bureau for a new one.";
    private static final String NOT_YOU = "That does not match our records. Check the last four characters of your ID or passport number.";

    private final PayEmployeeAccessRepository accessRepo;
    private final PayCertificateReleaseRepository releaseRepo;
    private final PayEmployeeRepository employeeRepo;
    private final PayClientRepository clientRepo;
    private final PortalUserRepository portalUserRepo;
    private final PasswordEncoder passwordEncoder;
    private final PortalJwtService portalJwtService;
    private final EmailService emailService;
    private final PayStaffDirectory staffDirectory;

    @Value("${app.frontend.url:http://localhost:5173}")
    private String frontendUrl;

    // ---- bureau side ----

    @Transactional(readOnly = true)
    public List<AccessRow> forClient(TenantId tenantId, UUID clientId) {
        UUID tid = tenantId.getValue();
        clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        Map<UUID, PayEmployeeAccess> latest = new HashMap<>();
        for (PayEmployeeAccess a : accessRepo.findByClient(tid, clientId)) {
            PayEmployeeAccess seen = latest.get(a.getPayEmployeeId());
            if (seen == null || (!seen.live() && a.live())) latest.put(a.getPayEmployeeId(), a); // newest first, but a live one beats a dead one
        }
        List<AccessRow> rows = new ArrayList<>();
        for (PayEmployee e : employeeRepo.findActiveByClient(clientId)) {
            PayEmployeeAccess a = latest.get(e.getId());
            rows.add(new AccessRow(e.getId(), e.getFullName(), e.getEmployeeNumber(), e.getEmail(), SelfServiceRules.last4(e.getIdNumber()) != null,
                    a == null ? null : a.getId(), a == null ? "NONE" : a.getStatus(), a == null ? null : a.getInvitedAt(),
                    a == null ? null : a.getAcceptedAt(), a == null ? null : a.getTokenExpiresAt()));
        }
        return rows;
    }

    /** Invites an employee, replacing a waiting invite. Refused while the employee already has active access. */
    @Transactional
    public AccessRow invite(TenantId tenantId, UUID clientId, UUID employeeId, UUID userId) {
        UUID tid = tenantId.getValue();
        PayClient client = clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        PayEmployee e = employeeRepo.findActiveById(tid, employeeId).filter(x -> x.getPayClientId().equals(clientId))
                .orElseThrow(() -> new ResourceNotFoundException("PayEmployee", employeeId.toString()));
        PayEmployeeAccess live = accessRepo.findLiveForEmployee(employeeId).orElse(null);
        String problem = SelfServiceRules.inviteProblem(e.getEmail(), e.getIdNumber(), e.getStatus(), live != null && SelfServiceRules.ACTIVE.equals(live.getStatus()));
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "CANNOT_INVITE");
        if (live != null) { live.revoke(userId); accessRepo.saveAndFlush(live); } // a waiting invite is replaced; its old link stops working
        String token = SelfServiceRules.newToken();
        PayEmployeeAccess a = accessRepo.save(PayEmployeeAccess.invite(e, e.getEmail(), SelfServiceRules.hashToken(token), userId));
        emailService.send(a.getInviteEmail(), client.getTradingName() + " has set up your payslips online",
                EmailTemplates.employeeInvite(e.getFirstName(), client.getTradingName(), frontendUrl + "/payroll-bureau/portal/employee/accept-invite?token=" + token));
        log.info("Employee self-service invite sent employee={} client={}", employeeId, clientId);
        return new AccessRow(e.getId(), e.getFullName(), e.getEmployeeNumber(), e.getEmail(), true, a.getId(), a.getStatus(), a.getInvitedAt(), null, a.getTokenExpiresAt());
    }

    /** Switches an employee's access off now, whatever its state. */
    @Transactional
    public void revoke(TenantId tenantId, UUID accessId, UUID userId) {
        PayEmployeeAccess a = accessRepo.findByTenantAndId(tenantId.getValue(), accessId).orElseThrow(() -> new ResourceNotFoundException("PayEmployeeAccess", accessId.toString()));
        if (SelfServiceRules.REVOKED.equals(a.getStatus())) return;
        a.revoke(userId);
        log.info("Employee self-service access switched off access={} by={}", accessId, userId);
    }

    @Transactional(readOnly = true)
    public List<Release> releases(TenantId tenantId, UUID clientId) {
        UUID tid = tenantId.getValue();
        Map<UUID, String> names = new HashMap<>();
        staffDirectory.activeStaff(tid).forEach(s -> names.put(s.userId(), s.name()));
        return releaseRepo.findByClient(tid, clientId).stream()
                .map(r -> new Release(r.getPeriod(), r.getTaxYear(), r.getReleasedAt(), names.get(r.getReleasedBy()))).toList();
    }

    /** Makes a period's tax certificate copies visible to the employees. Each employee still only sees theirs, and only if it has no blocking problem. */
    @Transactional
    public Release release(TenantId tenantId, UUID clientId, UUID userId, ReleaseRequest req) {
        UUID tid = tenantId.getValue();
        clientRepo.findActiveById(tid, clientId).orElseThrow(() -> new ResourceNotFoundException("PayClient", clientId.toString()));
        String period = req.period() == null ? "" : req.period().trim().toUpperCase();
        if (!period.equals("INTERIM") && !period.equals("ANNUAL")) throw new HandyFlowException("Period must be INTERIM or ANNUAL.", HttpStatus.BAD_REQUEST, "INVALID_PERIOD");
        if (req.taxYear() < 2020 || req.taxYear() > 2100) throw new HandyFlowException("Check the tax year.", HttpStatus.BAD_REQUEST, "INVALID_TAX_YEAR");
        PayCertificateRelease r = releaseRepo.find(tid, clientId, period, req.taxYear())
                .orElseGet(() -> releaseRepo.save(PayCertificateRelease.create(tid, clientId, period, req.taxYear(), userId)));
        return new Release(r.getPeriod(), r.getTaxYear(), r.getReleasedAt(), staffDirectory.find(tid, r.getReleasedBy()).map(s -> s.name()).orElse(null));
    }

    @Transactional
    public void unrelease(TenantId tenantId, UUID clientId, String period, int taxYear) {
        releaseRepo.find(tenantId.getValue(), clientId, period.toUpperCase(), taxYear).ifPresent(releaseRepo::delete);
    }

    // ---- employee side, before they have an account ----

    /**
     * Creates the employee's account from an invite. A wrong ID check counts against the invite, and it locks after five, so the link
     * cannot be used to guess someone's ID number. The counter is kept even though the request fails.
     */
    @Transactional(noRollbackFor = HandyFlowException.class)
    public RegisterResponse register(String inviteToken, String idLast4, String password) {
        PayEmployeeAccess a = checkedInvite(inviteToken, idLast4);
        PayEmployee e = employee(a);
        if (portalUserRepo.findByEmail(a.getInviteEmail()).isPresent()) {
            throw new HandyFlowException("An account already exists for this email. Sign in, then open this link again to add this employer.", HttpStatus.CONFLICT, "ACCOUNT_EXISTS");
        }
        String problem = SelfServiceRules.passwordProblem(password, a.getInviteEmail(), e.getFullName());
        if (problem != null) throw new HandyFlowException(problem, HttpStatus.BAD_REQUEST, "WEAK_PASSWORD");
        PortalUser user = portalUserRepo.save(PortalUser.create(a.getInviteEmail(), passwordEncoder.encode(password), e.getFullName()));
        a.activate(user.getId());
        log.info("Employee self-service account created employee={}", e.getId());
        return new RegisterResponse(portalJwtService.generateToken(user.getId(), user.getEmail()), user.getId(), user.getEmail(), user.getFullName(), a.getId());
    }

    /** A person who already has a portal sign-in adds this employer. Their sign-in email must be the one the invite went to. */
    @Transactional(noRollbackFor = HandyFlowException.class)
    public MyAccess link(UUID portalUserId, String inviteToken, String idLast4) {
        PayEmployeeAccess a = checkedInvite(inviteToken, idLast4);
        PortalUser user = portalUserRepo.findById(portalUserId).filter(PortalUser::isActive)
                .orElseThrow(() -> new HandyFlowException(BAD_INVITE, HttpStatus.BAD_REQUEST, "INVALID_INVITE"));
        if (!user.getEmail().equalsIgnoreCase(a.getInviteEmail())) throw new HandyFlowException(BAD_INVITE, HttpStatus.BAD_REQUEST, "INVALID_INVITE");
        a.activate(user.getId());
        PayEmployee e = employee(a);
        return new MyAccess(a.getId(), e.getFullName(), clientRepo.findActiveById(a.getTenantId(), a.getPayClientId()).map(PayClient::getTradingName).orElse(""));
    }

    private PayEmployeeAccess checkedInvite(String inviteToken, String idLast4) {
        PayEmployeeAccess a = inviteToken == null ? null : accessRepo.findByTokenHash(SelfServiceRules.hashToken(inviteToken.trim())).orElse(null);
        if (a == null || SelfServiceRules.registerProblem(a.getStatus(), a.getTokenExpiresAt(), Instant.now()) != null) {
            throw new HandyFlowException(BAD_INVITE, HttpStatus.BAD_REQUEST, "INVALID_INVITE");
        }
        PayEmployee e = employee(a);
        if (!SelfServiceRules.idMatches(e.getIdNumber(), idLast4)) {
            boolean locked = a.recordFailure();
            accessRepo.save(a);
            throw new HandyFlowException(locked ? BAD_INVITE : NOT_YOU, HttpStatus.BAD_REQUEST, locked ? "INVALID_INVITE" : "ID_MISMATCH");
        }
        return a;
    }

    private PayEmployee employee(PayEmployeeAccess a) {
        return employeeRepo.findActiveById(a.getTenantId(), a.getPayEmployeeId()).orElseThrow(() -> new HandyFlowException(BAD_INVITE, HttpStatus.BAD_REQUEST, "INVALID_INVITE"));
    }
}
