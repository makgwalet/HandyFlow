package za.co.handyflow.platform.identity.application.internal;

import org.springframework.beans.factory.annotation.Autowired;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.identity.access.SystemRoles;
import za.co.handyflow.platform.identity.domain.model.*;
import za.co.handyflow.platform.identity.domain.repository.*;
import za.co.handyflow.platform.identity.dto.request.*;
import za.co.handyflow.platform.identity.dto.response.*;
import za.co.handyflow.platform.shared.*;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserManagementService {

    @Autowired(required = false)
    private ListPages pages;

    private final UserRepository           userRepository;
    private final RoleRepository           roleRepository;
    private final PermissionRepository     permissionRepository;
    private final UserInvitationRepository invitationRepository;
    private final TenantRepository         tenantRepository;
    private final PasswordEncoder          passwordEncoder;
    private final EmailService             emailService;
    private final JwtService               jwtService;
    private final DisposableEmailChecker disposableEmailChecker;
    /**
     * Same accepted coupling as AuthService.subscriptionQueryFacade — see
     * that field's Javadoc for the full explanation. Used here for
     * getMaxUsers() during user invitation (seat-limit enforcement), which
     * has the same "entitlement is part of auth" justification.
     */
    private final za.co.handyflow.platform.billing.application.SubscriptionQueryFacade subscriptionQueryFacade;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final AccessAuditService       auditService;
    /** Optional so a service built by hand in a test still works. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LoginLockoutService signInLockout;
    /** Optional so a service built by hand in a test still works. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.identity.onboarding.LegalDocuments legal;
    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.identity.accounts.Accounts accounts;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.identity.access.RoleAssignments assignments;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.identity.access.Memberships memberships;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.identity.access.MembershipRights rights;

    private final RefreshTokenSecuritySweep securitySweep;
    private final TokenPermissions tokenPermissions;
    private final za.co.handyflow.platform.shared.TokenVersions tokenVersions;
    private final org.springframework.beans.factory.ObjectProvider<za.co.handyflow.platform.shared.TierLimitGate> tierGate;

    /** Base URL of the web app used in emailed links (property app.frontend.url, same as the other modules). */
    @org.springframework.beans.factory.annotation.Value("${app.frontend.url:" + FrontendLinks.DEFAULT + "}")
    private String frontendUrl = FrontendLinks.DEFAULT;

    // ── Helper: throw with 400 BAD_REQUEST ───────────────────────────────────
    private static HandyFlowException bad(String message) {
        return new HandyFlowException(message, HttpStatus.BAD_REQUEST, "BAD_REQUEST");
    }
    private static HandyFlowException notFound(String message) {
        return new HandyFlowException(message, HttpStatus.NOT_FOUND, "NOT_FOUND");
    }
    private static HandyFlowException lastOwner() {
        return new HandyFlowException("They are the only Owner. Make somebody else an Owner first.", HttpStatus.CONFLICT, "LAST_OWNER");
    }

    private static HandyFlowException forbidden(String message) {
        return new HandyFlowException(message, HttpStatus.FORBIDDEN, "FORBIDDEN");
    }

    // ── List users ───────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<UserResponse> getUsers(TenantId tenantId) {
        boolean showPermissions = GrantCeiling.callerAuthorities().contains("ROLE_READ");
        roleRepository.findWithPermissions(tenantId);   // or each person's roles would load their permissions one role at a time
        return userRepository.findByTenantIdOrderByLastNameAscFirstNameAsc(tenantId)
                .stream().map(u -> toUserResponse(u, showPermissions)).collect(Collectors.toList());
    }

    @Transactional(readOnly = true)
    public UserResponse getUser(TenantId tenantId, UUID userId) {
        // Another person's permission set is access-review data (audit F6): only role readers
        // see it. A user always sees their own.
        boolean own = userId.equals(currentUserIdOrNull());
        boolean showPermissions = own || GrantCeiling.callerAuthorities().contains("ROLE_READ");
        return toUserResponse(findUserInTenant(tenantId, userId), showPermissions);
    }



    // ── Update user ──────────────────────────────────────────────────────────

    @Transactional
    public UserResponse updateUser(TenantId tenantId, UUID userId, UpdateUserRequest req) {
        User user = findUserInTenant(tenantId, userId);

        if (req.firstName()  != null) user.setFirstName(req.firstName());
        if (req.lastName()   != null) user.setLastName(req.lastName());
        if (req.phone()      != null) user.setPhone(req.phone());
        if (req.jobTitle()   != null) user.setJobTitle(req.jobTitle());
        if (req.department() != null) user.setDepartment(req.department());

        if (req.roleId() != null) {
            Role role = roleRepository.findByIdAndTenantId(req.roleId(), tenantId)
                    .orElseThrow(() -> bad("Role not found"));

            // IAM Phase 0.1: grantor ceiling. Nobody changes their own role, nobody grants a role
            // above their own authority, and nobody edits someone who holds more than they do.
            Set<String> callerAuth = GrantCeiling.callerAuthorities();
            if (userId.equals(currentUserIdOrNull()))
                throw new HandyFlowException("You cannot change your own role. Ask another administrator.",
                        HttpStatus.FORBIDDEN, GrantCeiling.CODE);
            if (assignments != null) assignments.requireOwnerFor(tenantId, currentUserIdOrNull(), userId, role.getSystemKey());
            GrantCeiling.assertWithin(callerAuth, permissionNames(role), "assign the role " + role.getName());
            za.co.handyflow.platform.shared.TierLimitGate roleGate = tierGate == null ? null : tierGate.getIfAvailable();
            if (roleGate != null) roleGate.requireRoomForRoleChange(tenantId, userId, role.getId());
            GrantCeiling.assertWithin(callerAuth, user.getPermissionNames(),
                    "change the role of a user who has more access than you");

            // FIX (identity module modernization): nothing previously
            // stopped a tenant's only ADMIN from being reassigned to a
            // non-admin role — including by themselves, since this
            // endpoint has no self-edit restriction the way
            // setUserStatus()'s deactivate path does. That's a genuine
            // lockout: ROLE_MANAGE/USER_UPDATE are both ADMIN-only
            // permissions by default (see RoleService.createOwnerRole()),
            // so a tenant with zero remaining admins has no user left
            // who can grant admin back to anyone, including via this
            // same endpoint. Only blocks the specific case that causes
            // the lockout — moving the LAST active admin OFF the ADMIN
            // role — not admin-to-admin edits or changing a non-admin's
            // role, which are always safe.
            boolean wasActiveOwner = user.isActive()
                    && user.getRoles().stream().anyMatch(r -> SystemRoles.OWNER.equals(r.getSystemKey()));
            boolean stillOwner = SystemRoles.OWNER.equals(role.getSystemKey());
            if (wasActiveOwner && !stillOwner) {
                int activeOwners = userRepository.countByTenantIdAndRoleNameAndStatus(
                        tenantId, SystemRoles.OWNER, User.UserStatus.ACTIVE);
                if (activeOwners <= 1) {
                    throw lastOwner();
                }
            }

            Set<String> before = user.getRoles().stream().map(Role::getName).collect(Collectors.toCollection(TreeSet::new));
            if (assignments != null) assignments.because(currentUserIdOrNull(), "Role changed on the Team page");
            user.clearRoles();
            user.assignRole(role);
            if (assignments != null) assignments.accessChanged(userId);
            tokenVersions.bump(tenantId.getValue());
            auditService.record(tenantId, "USER_ROLE_CHANGED", "USER", user.getId(), user.getEmail(),
                    Map.of("roles", before), Map.of("roles", Set.of(role.getName())));
        }

        userRepository.save(user);
        log.info("Updated user={} in tenant={}", userId, tenantId);
        return toUserResponse(user);
    }

    // ── Deactivate / reactivate ──────────────────────────────────────────────

    /**
     * Lifts a person's temporary sign-in pause now (HR audit loose end). Needs the same right as editing a user; the reason is not asked for because nothing
     * about the person changes, but the action is recorded with who did it. Returns the minutes that were still left (0 when they were not paused).
     */
    @Transactional
    public int unlockSignIn(TenantId tenantId, UUID userId, UUID requestingUserId) {
        User user = findUserInTenant(tenantId, userId);
        int left = signInLockout == null ? 0 : signInLockout.clear(tenantId.getValue(), user.getEmail());
        auditService.record(tenantId, "USER_SIGNIN_UNLOCKED", "USER", user.getId(), user.getEmail(), null, Map.of("minutesLeft", left, "by", String.valueOf(requestingUserId)));
        return left;
    }

    @Transactional
    public UserResponse setUserStatus(TenantId tenantId, UUID userId,
                                      boolean active, UUID requestingUserId) {
        if (userId.equals(requestingUserId))
            throw bad("You cannot deactivate your own account");

        User user = findUserInTenant(tenantId, userId);

        // FIX (identity module modernization): the self-deactivation
        // check above only stops an admin locking THEMSELVES out — one
        // admin could still deactivate a DIFFERENT admin who happens to
        // be the tenant's last one, with the exact same end result (a
        // tenant with zero active admins, and therefore nobody left
        // with ROLE_MANAGE/USER_DEACTIVATE to undo it). Same guard
        // shape as updateUser()'s new role-reassignment check above;
        // only fires on the deactivate path (active=false) and only
        // when this user is currently an active admin.
        if (assignments != null) assignments.requireOwnerFor(tenantId, requestingUserId, userId, null);
        if (!active && user.isActive()
                && user.getRoles().stream().anyMatch(r -> SystemRoles.OWNER.equals(r.getSystemKey()))) {
            int activeOwners = userRepository.countByTenantIdAndRoleNameAndStatus(
                    tenantId, SystemRoles.OWNER, User.UserStatus.ACTIVE);
            if (activeOwners <= 1) {
                throw lastOwner();
            }
        }

        if (active) user.activate(); else user.deactivate();
        userRepository.save(user);
        if (memberships != null) {
            userRepository.flush();
            if (active) memberships.reopen(userId); else assignments.accessChanged(userId);
        }
        auditService.record(tenantId, active ? "USER_REACTIVATED" : "USER_DEACTIVATED", "USER",
                user.getId(), user.getEmail(), null, null);
        if (!active) {
            // IAM Phase 0.4: end the user's sessions now instead of when the refresh token next expires.
            // Their current access token can still work until it expires (at most the access-token lifetime) unless
            // token-version enforcement is on: bumping the tenant's version makes every earlier token stale, and a
            // refresh for this user is refused because the account is no longer active.
            tokenVersions.bump(tenantId.getValue());
            int revoked = securitySweep.revokeAllActiveSessionsForUser(user.getId());
            log.info("Deactivated user={}: revoked {} active session(s)", userId, revoked);
        }
        log.info("Set user={} active={} in tenant={}", userId, active, tenantId);
        return toUserResponse(user);
    }

    // ── Invitations ──────────────────────────────────────────────────────────

    @Transactional
    public InvitationResponse inviteUser(TenantId tenantId, UUID invitedBy,
                                         InviteUserRequest req) {
        if (disposableEmailChecker.isDisposable(req.email())) {
            throw new IllegalArgumentException(
                    "Please use a permanent email address to register — " +
                            "disposable/temporary email providers are not accepted"
            );
        }

        String email = req.email().toLowerCase().trim();

        // FIX: previously no check existed here at all — confirmed via
        // real testing that plans.max_users, which genuinely exists in
        // the schema, was never actually enforced anywhere. Any tenant
        // could invite unlimited users regardless of what their plan
        // pays for. Counts active users plus pending invitations
        // together — a pending invite that hasn't been accepted yet
        // still represents a seat that's about to be consumed, and
        // ignoring it would let someone send five simultaneous invites
        // to dodge a four-user limit.
        invitationRepository.markExpired(java.time.Instant.now(),
                UserInvitation.InvitationStatus.PENDING, UserInvitation.InvitationStatus.EXPIRED);
        int maxUsers = subscriptionQueryFacade.getMaxUsers(tenantId);
        if (maxUsers >= 0) { // -1 = unlimited, matching the same sentinel convention used elsewhere in this schema
            Integer activeUserCount = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM users WHERE tenant_id = ? AND status = 'ACTIVE' AND member_type <> 'WORKER'",
                    Integer.class, tenantId.getValue());
            long pendingInviteCount = invitationRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                    .filter(UserInvitation::isLive)   // expired invitations no longer hold a seat (audit F8)
                    .count();
            int currentTotal = (activeUserCount != null ? activeUserCount : 0) + (int) pendingInviteCount;

            if (currentTotal >= maxUsers) {
                // FIX: was HttpStatus.PAYMENT_REQUIRED (402) in an
                // earlier version of this fix. Confirmed via real testing
                // this collides with client.ts's account-lockout
                // interceptor — that logic correctly catches every 402
                // FeatureGuard throws (all genuine account-level
                // lockouts), but has no way to distinguish THIS 402 from
                // those, since it only checks status code. A routine
                // "you've hit your user limit" rejection was redirecting
                // straight to AccountLockedPage showing "your trial has
                // ended" — completely wrong message for what actually
                // happened. 409 is also a better semantic fit on its own
                // merits: this isn't "please pay us", it's "this action
                // conflicts with your current user count" — and it isn't
                // special-cased anywhere in client.ts, so it simply
                // propagates as a normal error for the calling UI to
                // handle inline, the correct behaviour for a
                // validation-style failure, not a full-page lockout.
                throw new HandyFlowException(
                        "Your plan allows up to " + maxUsers + " users. " +
                                "You currently have " + currentTotal + " (active + pending invites). " +
                                "Upgrade your plan to invite more.",
                        org.springframework.http.HttpStatus.CONFLICT, "USER_LIMIT_EXCEEDED");
            }
        }

        if (userRepository.existsByTenantIdAndEmail(tenantId, email))
            throw bad("A user with email " + email + " already exists in this company");

        // Tier limits owned by another module (Internal Audit). Nothing happens unless that business has switched enforcement on.
        za.co.handyflow.platform.shared.TierLimitGate gate = tierGate == null ? null : tierGate.getIfAvailable();
        if (gate != null) gate.requireRoomForInvitation(tenantId, req.roleId());

        // Cancel any existing pending invite for this email
        invitationRepository.findByTenantIdOrderByCreatedAtDesc(tenantId).stream()
                .filter(i -> i.getEmail().equalsIgnoreCase(email) && i.isPending())
                .forEach(i -> { i.cancel(); invitationRepository.save(i); });

        Role role = req.roleId() != null
                ? roleRepository.findByIdAndTenantId(req.roleId(), tenantId)
                .orElseThrow(() -> bad("Role not found"))
                : roleRepository.findByNameAndTenantId("EMPLOYEE", tenantId)
                .orElseGet(() -> createDefaultEmployeeRole(tenantId));

        // IAM Phase 0.1: cannot invite someone into a role that carries access the inviter lacks.
        if (assignments != null) assignments.requireOwnerFor(tenantId, invitedBy, null, role.getSystemKey());
        GrantCeiling.assertWithin(GrantCeiling.callerAuthorities(), permissionNames(role),
                "invite someone as " + role.getName());

        UserInvitation inv = UserInvitation.create(
                tenantId, email, req.firstName(), req.lastName(),
                req.jobTitle(), req.department(), role, invitedBy);
        invitationRepository.save(inv);
        auditService.record(tenantId, "INVITATION_CREATED", "INVITATION", inv.getId(), email,
                null, Map.of("role", role.getName()));

        boolean emailSent = sendInvitationEmail(inv, tenantId, invitedBy);

        log.info("Invited {} to tenant={}", email, tenantId);
        return toInvitationResponse(inv, emailSent);
    }

    /**
     * Sends the invitation email. Returns false when sending failed, so the caller can tell the
     * administrator instead of leaving a pending invitation nobody received (audit F9).
     */
    private boolean sendInvitationEmail(UserInvitation inv, TenantId tenantId, UUID invitedBy) {
        String link = FrontendLinks.to(frontendUrl, "/invite/accept?token=" + inv.getRawToken());
        String invitedByName = userRepository.findByIdAndTenantId(invitedBy, tenantId)
                .map(u -> u.getFirstName() + " " + u.getLastName())
                .orElse("A team member");
        String companyName = tenantRepository.findById(tenantId.getValue())
                .map(Tenant::getName)
                .orElse("your company");
        String html = EmailTemplates.userInvitation(
                inv.getFirstName(), invitedByName, companyName, inv.getRole().getName(), link);
        try {
            emailService.send(inv.getEmail(), "You've been invited to HandyFlow", html);
            return true;
        } catch (Exception e) {
            log.error("Failed to send invitation email to {}: {}", inv.getEmail(), e.getMessage());
            return false;
        }
    }

    /** New link and a fresh 72 hours for a pending or expired invitation; the old link stops working. */
    @Transactional
    public InvitationResponse resendInvitation(TenantId tenantId, UUID invitationId) {
        UserInvitation inv = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation", invitationId.toString()));
        if (!inv.getTenantId().equals(tenantId))
            throw notFound("Invitation not found");
        if (userRepository.existsByTenantIdAndEmail(tenantId, inv.getEmail()))
            throw bad("A user with email " + inv.getEmail() + " already exists in this company");
        try {
            inv.renew();
        } catch (IllegalStateException e) {
            throw bad("Only pending or expired invitations can be re-sent — this one is "
                    + inv.getStatus().name().toLowerCase() + ".");
        }
        invitationRepository.save(inv);
        UUID actor = currentUserIdOrNull();
        boolean emailSent = sendInvitationEmail(inv, tenantId, actor != null ? actor : inv.getInvitedBy());
        auditService.record(tenantId, "INVITATION_RESENT", "INVITATION", inv.getId(), inv.getEmail(), null, null);
        return toInvitationResponse(inv, emailSent);
    }

    @Transactional
    public List<InvitationResponse> getInvitations(TenantId tenantId) {
        // Report expiry as a status, not just a date (audit F8). Not read-only because it updates rows.
        invitationRepository.markExpired(java.time.Instant.now(),
                UserInvitation.InvitationStatus.PENDING, UserInvitation.InvitationStatus.EXPIRED);
        return invitationRepository.findByTenantIdOrderByCreatedAtDesc(tenantId)
                .stream().map(this::toInvitationResponse).collect(Collectors.toList());
    }

    @Transactional
    public void cancelInvitation(TenantId tenantId, UUID invitationId) {
        UserInvitation inv = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new ResourceNotFoundException("Invitation", invitationId.toString()));
        if (!inv.getTenantId().equals(tenantId))
            throw notFound("Invitation not found");
        // FIX (identity module modernization): previously cancelled
        // unconditionally regardless of current status — an already-
        // ACCEPTED invitation could be "cancelled" after the fact with
        // no error, silently rewriting history for a user who already
        // has a live account (TeamTab.tsx only shows the Cancel button
        // for PENDING rows, so this wasn't reachable from that UI, but
        // the endpoint itself had no such guard for any other caller).
        if (!inv.isPending())
            throw bad("Only pending invitations can be cancelled — this one is " +
                    inv.getStatus().name().toLowerCase() + ".");
        inv.cancel();
        invitationRepository.save(inv);
        auditService.record(tenantId, "INVITATION_CANCELLED", "INVITATION", inv.getId(), inv.getEmail(), null, null);
    }

    /** Validate a token for the accept-invite page — returns invitation details if valid. */
    @Transactional(readOnly = true)
    public InvitationResponse validateInvitationToken(String token) {
        UserInvitation inv = invitationRepository.findByTokenHash(UserInvitation.hashToken(token))
                .orElseThrow(() -> bad("Invalid or expired invitation link"));
        if (!inv.isPending())
            throw bad("This invitation has already been used or cancelled");
        if (inv.isExpired())
            throw bad("This invitation link has expired. Ask your admin to send a new one.");
        return toInvitationResponse(inv).withAccount(!accounts(inv).isEmpty());
    }

    /** The same address in other companies: this person can join with the password they already have. */
    private List<User> accounts(UserInvitation inv) {
        return userRepository.findSignInsByEmail(inv.getEmail().toLowerCase(Locale.ROOT)).stream()
                .filter(u -> u.isActive() && !u.getTenantId().equals(inv.getTenantId())).limit(10).toList();
    }

    /**
     * The password for the new membership. With an existing account it is the one the person already has, checked first; the link in the mailbox alone is not
     * enough for that, because it would tell whoever reads the mail that the guess was right.
     */
    private String passwordFor(UserInvitation inv, AcceptInvitationRequest req) {
        if (!Boolean.TRUE.equals(req.existingAccount())) return passwordEncoder.encode(req.password());
        UUID tenant = inv.getTenantId().getValue();
        int wait = signInLockout == null ? 0 : signInLockout.minutesLeft(tenant, inv.getEmail());
        if (wait == 0) {
            for (User u : accounts(inv)) if (passwordEncoder.matches(req.password(), u.getPasswordHash())) {
                if (signInLockout != null) signInLockout.succeeded(tenant, inv.getEmail());
                return u.getPasswordHash();
            }
            wait = signInLockout == null ? 0 : signInLockout.failed(tenant, inv.getEmail());
        }
        if (wait > 0) throw new HandyFlowException(LoginLockoutRules.lockedMessage(wait), HttpStatus.TOO_MANY_REQUESTS, "LOGIN_LOCKED");
        throw bad("That is not the password of your HandyFlow account.");
    }

    @Transactional
    public AuthResponse acceptInvitation(AcceptInvitationRequest req) {
        UserInvitation inv = invitationRepository.findByTokenHash(UserInvitation.hashToken(req.token()))
                .orElseThrow(() -> bad("Invalid or expired invitation link"));

        if (!inv.isPending())
            throw bad("This invitation has already been used or cancelled");
        if (inv.isExpired())
            throw bad("This invitation link has expired. Ask your admin to send a new one.");

        User user = User.create(
                inv.getTenantId(),
                inv.getEmail(),
                passwordFor(inv, req),
                inv.getFirstName(),
                inv.getLastName()
        );
        if (inv.getJobTitle()   != null) user.setJobTitle(inv.getJobTitle());
        if (inv.getDepartment() != null) user.setDepartment(inv.getDepartment());
        if (assignments != null) assignments.because(inv.getInvitedBy(), "Accepted an invitation");
        user.assignRole(inv.getRole());
        user.verifyEmail();   // the link was sent to this address and nowhere else
        userRepository.save(user);

        inv.accept();
        invitationRepository.save(inv);
        if (accounts != null) {
            userRepository.flush();
            accounts.confirmed(user.getId());   // joins the account when the person used its password; otherwise it is offered to them
        }
        if (legal != null && req.acceptedDocuments() != null && !req.acceptedDocuments().isEmpty()) {
            userRepository.flush();   // the acceptance refers to the person
            legal.accept(inv.getTenantId().getValue(), user.getId(), req.acceptedDocuments(), za.co.handyflow.platform.identity.onboarding.LegalDocuments.Source.INVITATION, null);
        }
        auditService.recordAs(inv.getTenantId(), user.getId(), user.getFirstName() + " " + user.getLastName(),
                "INVITATION_ACCEPTED", "USER", user.getId(), user.getEmail(),
                null, Map.of("role", inv.getRole().getName()));

        log.info("Invitation accepted: user={} tenant={}", user.getId(), inv.getTenantId());

        // FIX: same two bugs as AuthService.buildAuthResponse() — 86400L
        // hardcoded independent of JwtService's real configured expiry,
        // and subscriptionStatus missing entirely from the record this
        // constructs. Fetches the real Tenant rather than assuming
        // "ACTIVE" — accepting an invitation is normally sent by an
        // already-active tenant, but that's an assumption, not a
        // guarantee (a tenant could theoretically be suspended in the
        // window between an invite being sent and being accepted), and
        // AuthService already proves the real value is one query away.
        Tenant tenant = tenantRepository.findById(inv.getTenantId().getValue())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Tenant", inv.getTenantId().getValue().toString()));

        // Return an AuthResponse so the user is logged in immediately after accepting
        if (rights != null) userRepository.flush();
        var now = rights == null ? null : rights.of(user.getId());
        UUID tenantUuid = inv.getTenantId().getValue();
        java.util.Set<String> permissions = tokenPermissions.forToken(tenantUuid, now == null ? user.getPermissionNames() : now.permissions());
        String token = now == null
                ? jwtService.generateToken(user.getId(), tenantUuid, user.getEmail(), user.getFirstName(), user.getLastName(), permissions)
                : jwtService.generateToken(user.getId(), tenantUuid, user.getEmail(), user.getFirstName(), user.getLastName(), permissions, now.version(), now.readAt());
        return new AuthResponse(
                token, "Bearer", jwtService.getExpirationSeconds(),
                user.getId(),
                inv.getTenantId().getValue(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                permissions,
                tenant.getStatus().name()
        );
    }

    // ── Roles ────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public List<RoleResponse> getRoles(TenantId tenantId) {
        Map<UUID, Integer> people = new HashMap<>();
        for (Object[] r : userRepository.countByRole(tenantId)) people.put((UUID) r[0], ((Number) r[1]).intValue());
        return roleRepository.findWithPermissions(tenantId).stream()
                .map(role -> toRoleResponse(role, people.getOrDefault(role.getId(), 0))).collect(Collectors.toList());
    }

    @Transactional
    public RoleResponse createRole(TenantId tenantId, CreateRoleRequest req) {
        if (roleRepository.existsByNameAndTenantId(req.name().toUpperCase().trim(), tenantId))
            throw bad("A role named '" + req.name() + "' already exists");

        Role role = Role.create(tenantId, req.name(), req.description());
        if (req.permissionIds() != null && !req.permissionIds().isEmpty()) {
            List<Permission> requested = permissionRepository.findAllById(req.permissionIds());
            // IAM Phase 0.1: a role cannot carry access its creator does not hold.
            GrantCeiling.assertWithin(GrantCeiling.callerAuthorities(),
                    requested.stream().map(Permission::getName).collect(Collectors.toSet()),
                    "create this role");
            requested.forEach(role::addPermission);
        }

        roleRepository.save(role);
        auditService.record(tenantId, "ROLE_CREATED", "ROLE", role.getId(), role.getName(), null,
                Map.of("permissions", permissionNames(role)));
        log.info("Created role={} in tenant={}", role.getName(), tenantId);
        return toRoleResponse(role, 0);
    }

    @Transactional
    public RoleResponse updateRolePermissions(TenantId tenantId, UUID roleId,
                                              Set<UUID> permissionIds) {
        Role role = roleRepository.findByIdAndTenantId(roleId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Role", roleId.toString()));

        if (SystemRoles.fixed(role.getSystemKey()))
            throw new HandyFlowException("The rights of " + role.getName() + " are set by HandyFlow. Copy the role to change them.", HttpStatus.FORBIDDEN, "ROLE_IS_SYSTEM");

        Set<String> before = permissionNames(role);
        List<Permission> requested = (permissionIds != null && !permissionIds.isEmpty())
                ? permissionRepository.findAllById(permissionIds) : List.of();
        Set<String> after = requested.stream().map(Permission::getName).collect(Collectors.toCollection(TreeSet::new));
        // IAM Phase 0.1: only permissions the caller holds can be ADDED. Removing is always allowed.
        Set<String> added = new TreeSet<>(after);
        added.removeAll(before);
        GrantCeiling.assertWithin(GrantCeiling.callerAuthorities(), added, "add these permissions to the role");
        za.co.handyflow.platform.shared.TierLimitGate permGate = tierGate == null ? null : tierGate.getIfAvailable();
        if (permGate != null) permGate.requireRoomForRolePermissions(tenantId, roleId, added);

        role.clearPermissions();
        requested.forEach(role::addPermission);

        roleRepository.save(role);
        tokenVersions.bump(tenantId.getValue());
        auditService.record(tenantId, "ROLE_PERMISSIONS_CHANGED", "ROLE", role.getId(), role.getName(),
                Map.of("permissions", new TreeSet<>(before)), Map.of("permissions", after));
        log.info("Updated permissions for role={} in tenant={}", roleId, tenantId);
        return toRoleResponse(role,
                userRepository.countByTenantIdAndRoleName(tenantId, role.getName()));
    }

    @Transactional(readOnly = true)
    public List<PermissionResponse> getAllPermissions() {
        return permissionRepository.findAll().stream()
                .map(p -> new PermissionResponse(p.getId(), p.getName(), p.getDescription(), PermissionResponse.groupOf(p.getName())))
                .collect(Collectors.toList());
    }

    // ── Helpers ──────────────────────────────────────────────────────────────

    private User findUserInTenant(TenantId tenantId, UUID userId) {
        return userRepository.findByIdAndTenantId(userId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("User", userId.toString()));
    }

    private Role createDefaultEmployeeRole(TenantId tenantId) {
        Role employee = Role.create(tenantId, "EMPLOYEE", "Standard employee access");
        permissionRepository.findByNameIn(Set.of(
                "USER_READ", "CUSTOMER_READ", "INVOICE_READ",
                "BILLING_READ", "REPORT_VIEW"
        )).forEach(employee::addPermission);
        return roleRepository.save(employee);
    }

    private static Set<String> permissionNames(Role r) {
        return r.getPermissions().stream().map(Permission::getName).collect(Collectors.toCollection(TreeSet::new));
    }

    private static UUID currentUserIdOrNull() {
        try { return TenantContext.getCurrentUserId(); } catch (RuntimeException e) { return null; }
    }

    /** Recent access changes for the tenant (newest first). */
    @Transactional(readOnly = true)
    public List<AccessAuditEventResponse> getAccessAudit(TenantId tenantId, int limit) {
        return auditService.recent(tenantId, limit);
    }

    private UserResponse toUserResponse(User u) {
        return toUserResponse(u, true);
    }

    private UserResponse toUserResponse(User u, boolean includePermissions) {
        return new UserResponse(
                u.getId(), u.getEmail(),
                u.getFirstName(), u.getLastName(),
                u.getPhone(), u.getJobTitle(), u.getDepartment(),
                u.getStatus().name(),
                u.getRoles().stream().map(Role::getName).collect(Collectors.toSet()),
                includePermissions ? u.getPermissionNames() : Set.of(),
                u.getCreatedAt()
        );
    }

    private RoleResponse toRoleResponse(Role r, int count) {
        return new RoleResponse(
                r.getId(), r.getName(), r.getDescription(),
                r.getPermissions().stream()
                        .map(Permission::getName).collect(Collectors.toSet()),
                count, r.getSystemKey(), r.getModuleKey()
        );
    }

    private InvitationResponse toInvitationResponse(UserInvitation inv) {
        return toInvitationResponse(inv, null);
    }

    private InvitationResponse toInvitationResponse(UserInvitation inv, Boolean emailSent) {
        return new InvitationResponse(
                inv.getId(), inv.getEmail(),
                inv.getFirstName(), inv.getLastName(),
                inv.getJobTitle(), inv.getDepartment(),
                inv.getRole().getName(),
                inv.getStatus().name(),
                inv.getExpiresAt(), inv.getCreatedAt(), emailSent, null
        );
    }

    @Transactional
    public UserResponse updateOwnProfile(UUID userId, TenantId tenantId,
                                         UpdateProfileRequest req) {
        User user = findUserInTenant(tenantId, userId);
        user.setFirstName(req.firstName());
        user.setLastName(req.lastName());
        if (req.phone()      != null) user.setPhone(req.phone());
        if (req.jobTitle()   != null) user.setJobTitle(req.jobTitle());
        if (req.department() != null) user.setDepartment(req.department());
        userRepository.save(user);
        log.info("User updated own profile: userId={}", userId);
        return toUserResponse(user);
    }

    // ── B3: Change own password ───────────────────────────────────────────────

    @Transactional
    public void changePassword(UUID userId, TenantId tenantId,
                               ChangePasswordRequest req) {
        User user = findUserInTenant(tenantId, userId);

        if (!passwordEncoder.matches(req.currentPassword(), user.getPasswordHash())) {
            throw bad("Current password is incorrect");
        }
        if (req.currentPassword().equals(req.newPassword())) {
            throw bad("New password must be different from your current password");
        }

        user.setPasswordHash(passwordEncoder.encode(req.newPassword()));
        userRepository.save(user);
        // Every session ends (H9). The controller then opens a new one for the device that made the change: the refresh cookie is only sent to
        // /api/v1/auth, so this request cannot say which of the old sessions is its own.
        if (accounts != null) {
            userRepository.flush();
            for (var m : accounts.sharing(userId)) if (!m.userId().equals(userId)) securitySweep.revokeAllActiveSessionsForUser(m.userId());
            accounts.passwordChanged(userId, user.getPasswordHash(), java.time.Instant.now());
        }
        securitySweep.revokeAllActiveSessionsForUser(userId);
        log.info("User changed password: userId={}", userId);
    }

    // ── One page at a time ──────────────────────────────────────────────────────

    /** {@link #getUsers}, one page at a time and without anybody's rights: a list of people does not need them. */
    @Transactional(readOnly = true)
    public ListPage<UserListItem> getUsersPage(TenantId tenantId, String status, ListRequest ask) {
        return pages.rows(ListQuery.of("users", tenantId).and("r.member_type <> 'WORKER'").and("r.status = ?", status == null ? null : status.trim().toUpperCase())
                        .search("r.first_name || ' ' || r.last_name", "r.email", "r.job_title", "r.department")
                        .by("lastName", ListQuery.Key.text("r.last_name"), ListQuery.Key.text("r.first_name")).by("email", ListQuery.Key.text("r.email")).newest("createdAt", ListQuery.Key.time("r.created_at")),
                ask, "r.id, r.email, r.first_name, r.last_name, r.phone, r.job_title, r.department, r.status, r.created_at, "
                        + "ARRAY(SELECT ro.name::text FROM user_roles ur JOIN roles ro ON ro.id = ur.role_id WHERE ur.user_id = r.id ORDER BY 1)",
                (rs, i) -> new UserListItem(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8),
                        List.of((String[]) rs.getArray(10).getArray()), rs.getTimestamp(9).toInstant()));
    }

    /** {@link #getInvitations}, one page at a time. Not read-only for the same reason. */
    @Transactional
    public ListPage<InvitationResponse> getInvitationsPage(TenantId tenantId, String status, ListRequest ask) {
        invitationRepository.markExpired(java.time.Instant.now(), UserInvitation.InvitationStatus.PENDING, UserInvitation.InvitationStatus.EXPIRED);
        return pages.page(ListQuery.of("user_invitations", tenantId).and("r.status = ?", status == null ? null : status.trim().toUpperCase())
                        .search("r.email", "COALESCE(r.first_name, '') || ' ' || COALESCE(r.last_name, '')").newest("createdAt", ListQuery.Key.time("r.created_at")).by("email", ListQuery.Key.text("r.email")),
                ask, UserInvitation.class, UserInvitation::getId, found -> found.stream().map(this::toInvitationResponse).toList());
    }
}
