package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import za.co.handyflow.platform.identity.domain.model.Role;
import za.co.handyflow.platform.identity.domain.model.Tenant;
import za.co.handyflow.platform.identity.domain.model.User;
import za.co.handyflow.platform.identity.domain.repository.TenantRepository;
import za.co.handyflow.platform.identity.domain.repository.UserRepository;
import za.co.handyflow.platform.identity.dto.request.LoginRequest;
import za.co.handyflow.platform.identity.dto.request.RegisterRequest;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.accounts.Accounts;
import za.co.handyflow.platform.identity.mfa.MfaService;
import za.co.handyflow.platform.identity.onboarding.SlugRules;
import za.co.handyflow.platform.billing.application.SubscriptionQueryFacade;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.EmailTemplates;
import za.co.handyflow.platform.shared.FrontendLinks;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.JwtService;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    /**
     * ACCEPTED CROSS-MODULE COUPLING — DO NOT "FIX" WITHOUT RE-READING THIS.
     * <p>
     * identity depending on billing.SubscriptionQueryFacade here, combined
     * with billing.BillingEventHandlers listening to identity's
     * TenantCreatedEvent the other way, forms the one remaining cycle
     * ArchitectureVerificationTest reports (see HandyFlow BOS Discovery doc,
     * Section 31.3, decision Q19). This was evaluated and deliberately kept:
     * unlike every other violation found during that audit, this one isn't
     * a scheduler or filter reaching somewhere it didn't need to — knowing
     * whether a tenant's subscription is active genuinely is part of
     * answering "can this user log in," so the coupling reflects the real
     * shape of the domain, not an accident.
     * <p>
     * If this ever needs to become a real zero-cycle boundary (e.g. identity
     * needs to become independently deployable/swappable), the fix is:
     * billing publishes its own subscription-change events in addition to
     * consuming TenantCreatedEvent, and identity maintains a local
     * read-model cache instead of calling out live here. That's a real
     * feature addition (new events, a cache table, staleness handling to
     * design), not a quick move — tracked as Q19-alt, not scheduled now.
     */
    private final SubscriptionQueryFacade subscriptionQueryFacade;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RoleService roleService;
    private final EmailService emailService;
    private final EmailVerificationService emailVerificationService;
    private final DisposableEmailChecker disposableEmailChecker;
    private final TokenPermissions tokenPermissions;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private SsoPolicyService ssoPolicy;

    /** Optional so a hand-built service still works; without it (or with its setting off) there is no lockout, as before. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private LoginLockoutService lockout;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private MfaService mfa;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private Accounts accounts;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.identity.access.RoleAssignments assignments;

    /** Optional so a hand-built service still works; in the application it is always there. */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.identity.access.MembershipRights rights;

    /** Address of the web app, for links in emails. */
    @org.springframework.beans.factory.annotation.Value("${app.frontend.url:" + FrontendLinks.DEFAULT + "}")
    private String frontendUrl = FrontendLinks.DEFAULT;

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        // FIX: registration previously validated only email format, with
        // no check against disposable/throwaway providers — a real abuse
        // vector given the auto-granted free trial below. Checked
        // first, before any database uniqueness queries, so an obviously
        // invalid signup fails as cheaply as possible.
        if (disposableEmailChecker.isDisposable(request.email())) {
            throw new IllegalArgumentException(
                    "Please use a permanent email address to register — " +
                            "disposable/temporary email providers are not accepted"
            );
        }

        // Nobody chooses the slug any more; the older sign-up call may still send one.
        String slug = request.slug() == null || request.slug().isBlank() ? SlugRules.free(request.companyName(), tenantRepository::existsBySlug) : request.slug();
        if (request.slug() != null && tenantRepository.existsBySlug(slug)) {
            throw new IllegalArgumentException(
                    "Slug '" + slug + "' is already taken"
            );
        }

        if (tenantRepository.existsByEmail(request.email())) {
            throw new IllegalArgumentException(
                    "A company is already registered with this email"
            );
        }

        // moduleKeys passed via event — billing listens and activates modules
        Tenant tenant = Tenant.register(
                request.companyName(),
                slug,
                request.email(),
                request.phone(),
                request.businessType(),
                request.promoCode(),
                request.moduleKeys()
        );
        tenantRepository.save(tenant);

        Role ownerRole = roleService.createOwnerRole(tenant.getTenantId());
        // The three Creative Studio starting roles. Nobody is given them; the owner holds OWNER.
        roleService.seedStartingRoles(tenant.getTenantId());

        User owner = User.create(
                tenant.getTenantId(),
                request.email(),
                passwordEncoder.encode(request.password()),
                request.firstName(),
                request.lastName()
        );
        if (assignments != null) assignments.because(null, "Signed the company up");
        owner.assignRole(ownerRole);
        userRepository.save(owner);

        log.info("Registered new tenant={} owner={}", tenant.getSlug(), owner.getId());

        // NEW: previously nothing sent here at all — confirmed zero
        // emails fired anywhere in this method. A failed send must never
        // block registration itself, which is why the account is already
        // fully created and saved above before this runs.
        //
        // Token created first specifically so the welcome email below
        // can carry the real verify link — merged into the same email
        // rather than a separate second one (see EmailTemplates.
        // registrationConfirmation()'s own comment for why).
        try {
            String verifyToken = emailVerificationService.createToken(owner.getId(), tenant.getId());
            String verifyLink = FrontendLinks.to(frontendUrl, "/verify-email?token=" + verifyToken);
            String welcome = EmailTemplates.registrationConfirmation(
                    owner.getFirstName(), tenant.getName(), tenant.getSlug(),
                    subscriptionQueryFacade.moduleNames(request.moduleKeys()), verifyLink, subscriptionQueryFacade.getTrialDays());
            // Only when the company is really saved: a sign-up that fails must not be welcomed, with a link that does not work.
            afterCommit(() -> {
                try {
                    emailService.send(owner.getEmail(), "Welcome to HandyFlow — your account is ready", welcome);
                } catch (RuntimeException e) {
                    log.error("Failed to send registration confirmation to={}: {}", owner.getEmail(), e.getMessage());
                }
            });
        } catch (Exception e) {
            log.error("Failed to send registration confirmation to={}: {}", owner.getEmail(), e.getMessage());
        }

        return buildAuthResponse(owner, tenant);
    }

    private static void afterCommit(Runnable task) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) { task.run(); return; }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override public void afterCommit() { task.run(); }
        });
    }

    /** A company to choose from when one email address and password fit more than one. */
    public record Company(String slug, String name) {}

    /**
     * How far a sign-in got.
     *
     * @param session   there is a session, and nothing else to do
     * @param challenge to send back with the code (needs CODE) or while setting up the app (needs SETUP)
     * @param companies to choose from; then sign in again with the slug
     */
    public record SignIn(AuthResponse session, MfaService.Kind needs, String challenge, List<Company> companies) {
        static SignIn of(AuthResponse session) { return new SignIn(session, null, null, List.of()); }
    }

    /** For a caller that can only show a session or an error: the older web call and the phone apps. They may send the code along with the password. */
    @Transactional(readOnly = true)
    public AuthResponse login(LoginRequest request) {
        Candidate who = authenticate(request.email(), request.password(), request.tenantSlug(), null);
        User user = who.user();
        Tenant tenant = who.tenant();
        MfaService.Kind needs = needs(user, tenant);
        if (needs == MfaService.Kind.SETUP) throw new HandyFlowException("Your role needs two-step sign-in. Sign in on the web first to set it up.", HttpStatus.FORBIDDEN, "MFA_SETUP_REQUIRED");
        if (needs == MfaService.Kind.CODE) {
            if (request.code() == null || request.code().isBlank()) throw new HandyFlowException("Enter the code from your authenticator app.", HttpStatus.FORBIDDEN, "MFA_REQUIRED");
            mfa.check(user.getId(), request.code(), Instant.now());
        }
        return session(user, tenant);
    }

    /** The first step of signing in on the web. The company is only asked for when it is not clear which one is meant. */
    @Transactional(readOnly = true)
    public SignIn signIn(String email, String password, String slug) {
        List<Company> choose = new ArrayList<>();
        Candidate who = authenticate(email, password, slug, choose);
        if (who == null) return new SignIn(null, null, null, choose);
        User user = who.user();
        Tenant tenant = who.tenant();
        MfaService.Kind needs = needs(user, tenant);
        return needs == null ? SignIn.of(session(user, tenant)) : new SignIn(null, needs, mfa.challenge(tenant.getId(), user.getId(), needs, Instant.now()), List.of());
    }

    /**
     * Opens another company of the same person without asking for the password again. What the other company asks for beside the password still holds: a code, setting
     * up the app, or single sign-on only. A company that is not linked to the caller's account is "not found", whether it exists or not.
     */
    @Transactional(readOnly = true)
    public SignIn switchTo(UUID userId, UUID membershipId) {
        Accounts.Membership m = accounts == null ? null : accounts.linkedTo(userId, membershipId);
        if (m == null) throw Accounts.notFound();
        User user = userRepository.findByIdAndTenantId(m.userId(), TenantId.of(m.tenantId())).orElseThrow(Accounts::notFound);
        Tenant tenant = tenantOf(user);
        if (!tenant.isActive() || !user.isActive()) throw new HandyFlowException("This company is not open to you at the moment.", HttpStatus.CONFLICT, "COMPANY_CLOSED");
        if (ssoPolicy != null) ssoPolicy.requirePasswordAllowed(tenant.getTenantId(), user.getId(), user.getEmail());
        MfaService.Kind needs = needs(user, tenant);
        log.info("Switching company: from user={} to user={} tenant={}", userId, user.getId(), tenant.getId());
        return needs == null ? SignIn.of(session(user, tenant)) : new SignIn(null, needs, mfa.challenge(tenant.getId(), user.getId(), needs, Instant.now()), List.of());
    }

    /** The second step: the code of the app, or a recovery code. */
    @Transactional(readOnly = true)
    public AuthResponse signInWithCode(String challenge, String code) {
        MfaService.Challenge c = mfa.open(challenge, MfaService.Kind.CODE, Instant.now());
        mfa.check(c.userId(), code, Instant.now());
        return finish(challenge, c);
    }

    /** For someone whose grace period is over: the secret to scan before the first session. */
    @Transactional(readOnly = true)
    public MfaService.Setup beginSetup(String challenge) {
        MfaService.Challenge c = mfa.open(challenge, MfaService.Kind.SETUP, Instant.now());
        return mfa.begin(c.tenantId(), c.userId(), userOf(c).getEmail(), false);
    }

    public record SetUp(AuthResponse session, List<String> recoveryCodes) {}

    @Transactional(readOnly = true)
    public SetUp confirmSetup(String challenge, String code) {
        MfaService.Challenge c = mfa.open(challenge, MfaService.Kind.SETUP, Instant.now());
        List<String> codes = mfa.confirm(c.userId(), code, Instant.now());
        return new SetUp(finish(challenge, c), codes);
    }

    private AuthResponse finish(String challenge, MfaService.Challenge c) {
        User user = userOf(c);
        Tenant tenant = tenantOf(user);
        // Ten minutes may have passed since the password.
        if (!tenant.isActive() || !user.isActive()) throw new HandyFlowException("Your account has been deactivated", HttpStatus.CONFLICT, "ACCOUNT_INACTIVE");
        mfa.close(challenge, Instant.now());
        return session(user, tenant);
    }

    private User userOf(MfaService.Challenge c) {
        return userRepository.findByIdAndTenantId(c.userId(), TenantId.of(c.tenantId())).orElseThrow(() -> new HandyFlowException("User not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private Tenant tenantOf(User user) {
        return tenantRepository.findById(user.getTenantId().getValue()).orElseThrow(() -> new HandyFlowException("Company not found", HttpStatus.NOT_FOUND, "NOT_FOUND"));
    }

    private MfaService.Kind needs(User user, Tenant tenant) { return mfa == null ? null : mfa.needed(tenant.getId(), user.getId(), user.getPermissionNames(), Instant.now()); }

    private AuthResponse session(User user, Tenant tenant) {
        log.info("User logged in: userId={} tenantId={}", user.getId(), tenant.getId());
        return buildAuthResponse(user, tenant);
    }

    /**
     * The person behind an address and a password. Without a slug every company that has the address is tried. When the password fits more than one, the
     * choices go into {@code choose} and the answer is null; a caller that cannot show choices passes null and gets an error instead.
     */
    private Candidate authenticate(String typedEmail, String password, String slug, List<Company> choose) {
        String email = typedEmail.trim();
        List<Candidate> candidates;
        if (slug == null || slug.isBlank()) candidates = everywhere(email);
        else {
            Tenant tenant = tenantRepository.findBySlug(slug).orElseThrow(() -> new IllegalArgumentException("No company found with slug: " + slug));
            if (!tenant.isActive()) throw new IllegalStateException("This account is suspended or cancelled");
            candidates = List.of(new Candidate(tenant, userRepository.findByEmailAndTenantId(email, tenant.getTenantId()).orElse(null)));
        }

        // Temporary lockout after repeated wrong passwords (off unless configured). Checked before the password, whatever is typed, and kept
        // for unknown addresses too, so the answer never shows whether an account exists.
        List<Candidate> open = new ArrayList<>();
        int shortest = 0;
        for (Candidate c : candidates) {
            int wait = locks(c) ? lockout.minutesLeft(c.lockKey(), email) : 0;
            if (wait == 0) open.add(c); else shortest = shortest == 0 ? wait : Math.min(shortest, wait);
        }
        if (open.isEmpty() && shortest > 0) throw loginLocked(shortest);

        // Linked companies share one hash, which is then tried once.
        java.util.Map<String, Boolean> tried = new java.util.HashMap<>();
        List<Candidate> right = open.stream().filter(c -> c.user() != null && tried.computeIfAbsent(c.user().getPasswordHash(), h -> passwordEncoder.matches(password, h))).toList();
        if (right.isEmpty()) {
            if (open.stream().allMatch(c -> c.user() == null)) passwordEncoder.matches(password, NOBODY);   // takes as long as for an address that exists
            int wait = 0;
            for (Candidate c : open) if (locks(c)) wait = Math.max(wait, lockout.failed(c.lockKey(), email));
            // With a company named, the other companies of the same account count it too: it is one password, and naming each in turn must not give more tries.
            for (UUID other : linkedKeys(open)) lockout.failed(other, email);
            if (wait > 0) throw loginLocked(wait);
            throw new IllegalArgumentException("Invalid email or password");
        }
        for (Candidate c : right) if (locks(c)) lockout.succeeded(c.lockKey(), email);

        List<Candidate> usable = right.stream().filter(c -> c.user().isActive() && c.tenant().isActive()).toList();
        if (usable.isEmpty()) throw new IllegalStateException(right.stream().anyMatch(c -> c.tenant().isActive()) ? "Your account has been deactivated" : "This account is suspended or cancelled");
        if (usable.size() > 1) {
            if (choose == null) throw new HandyFlowException("You work for more than one company. Fill in the company as well.", HttpStatus.CONFLICT, "COMPANY_REQUIRED");
            usable.stream().map(c -> new Company(c.tenant().getSlug(), c.tenant().getName())).sorted(java.util.Comparator.comparing(Company::name, String.CASE_INSENSITIVE_ORDER)).forEach(choose::add);
            return null;
        }
        Candidate one = usable.get(0);

        // Single sign-on: where a company enforces it, a correct password is not enough. Checked after the password so that only
        // someone who knows it learns that SSO is required.
        if (ssoPolicy != null) {
            ssoPolicy.requirePasswordAllowed(one.tenant().getTenantId(), one.user().getId(), one.user().getEmail());
        }
        return one;
    }

    /** @param tenant null for an address that no company has; the pause is then kept under a company that does not exist, so that it looks the same from outside */
    private record Candidate(Tenant tenant, User user) {
        UUID lockKey() { return tenant == null ? new UUID(0, 0) : tenant.getTenantId().getValue(); }
    }

    /** More than anyone has; it keeps one request from costing much time. */
    private static final int MOST_COMPANIES = 10;
    /** BCrypt of a random word nobody has. */
    private static final String NOBODY = "$2a$12$R9h/cIPz0gi.URNNX3kh2OPST9/PgBkqquzi.Ss7KIUgO2t0jWMUW";

    private List<Candidate> everywhere(String email) {
        List<Candidate> out = new ArrayList<>();
        for (User u : userRepository.findSignInsByEmail(email.toLowerCase(java.util.Locale.ROOT)))
            if (out.size() < MOST_COMPANIES) tenantRepository.findById(u.getTenantId().getValue()).ifPresent(t -> out.add(new Candidate(t, u)));
        return out.isEmpty() ? List.of(new Candidate(null, null)) : out;
    }

    /** The companies that share the password of these candidates and are not among them. */
    private java.util.Set<UUID> linkedKeys(List<Candidate> candidates) {
        if (accounts == null || lockout == null) return java.util.Set.of();
        java.util.Set<UUID> out = new java.util.LinkedHashSet<>();
        for (Candidate c : candidates) if (c.user() != null) accounts.sharing(c.user().getId()).forEach(m -> { if (lockout.enabled(m.tenantId())) out.add(m.tenantId()); });
        candidates.forEach(c -> out.remove(c.lockKey()));
        return out;
    }

    private boolean locks(Candidate c) { return lockout != null && lockout.enabled(c.lockKey()); }

    private static HandyFlowException loginLocked(int minutes) {
        return new HandyFlowException(
                za.co.handyflow.platform.identity.domain.model.LoginLockoutRules.lockedMessage(minutes),
                HttpStatus.TOO_MANY_REQUESTS, "LOGIN_LOCKED");
    }

    private AuthResponse buildAuthResponse(User user, Tenant tenant) {
        // Read again and in one go with the access version, see MembershipRights. Flushed first: at a sign-up the person was only just added.
        if (rights != null) userRepository.flush();
        var now = rights == null ? null : rights.of(user.getId());
        java.util.Set<String> permissions = tokenPermissions.forToken(tenant.getId(), now == null ? user.getPermissionNames() : now.permissions());
        String token = now == null
                ? jwtService.generateToken(user.getId(), tenant.getId(), user.getEmail(), user.getFirstName(), user.getLastName(), permissions)
                : jwtService.generateToken(user.getId(), tenant.getId(), user.getEmail(), user.getFirstName(), user.getLastName(), permissions, now.version(), now.readAt());

        // FIX: expiresIn was hardcoded to 86400L, completely independent
        // of JwtService's own configured app.security.jwt.expiration-ms —
        // the two could silently drift apart with no compile-time or
        // runtime signal. Now derived from the same value the token
        // itself is actually signed with.
        //
        // FIX: subscriptionStatus previously read tenant.getStatus() —
        // confirmed via real testing this is a completely separate,
        // disconnected status field from Subscription.status, which is
        // what FeatureGuard actually enforces against at module-access
        // time. A tenant could be genuinely SUSPENDED (FeatureGuard
        // correctly blocking every module) while Tenant.status still
        // showed TRIAL, meaning this field would never reflect the real
        // suspension and LoginPage.tsx's redirect to AccountLockedPage
        // could never fire despite the tenant actually being locked out.
        // SubscriptionQueryFacade is the same cross-module-safe facade
        // pattern used elsewhere in this codebase (IdentityFacade,
        // TenantFacade) — not a new sync point to maintain, just reading
        // from the one source that's already correct. Also a strict
        // improvement on its own merits: Subscription's status enum
        // includes PAST_DUE, which TenantStatus has no way to represent
        // at all.
        //
        // At a sign-up there is no subscription yet: BillingEventHandlers makes it after the company is saved. So a missing one is an
        // ordinary answer (null) and not an exception, which would cancel the whole sign-up even when it is caught here.
        String subscriptionStatus;
        try {
            subscriptionStatus = subscriptionQueryFacade.findStatus(tenant.getTenantId()).orElse(null);
        } catch (Exception e) {
            log.warn("Could not resolve subscription status for tenant={}: {}", tenant.getId(), e.getMessage());
            subscriptionStatus = null;
        }

        return new AuthResponse(
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                user.getId(),
                tenant.getId(),
                user.getEmail(),
                user.getFirstName(),
                user.getLastName(),
                permissions,
                subscriptionStatus
        );
    }
}