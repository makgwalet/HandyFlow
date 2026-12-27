package za.co.handyflow.platform.config;

import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import za.co.handyflow.platform.admin.api.AdminJwtFilter;
import za.co.handyflow.platform.security.infrastructure.ApiKeyAuthFilter;
import za.co.handyflow.platform.security.infrastructure.GuardJwtFilter;
import za.co.handyflow.platform.shared.JwtAuthFilter;
import za.co.handyflow.platform.shared.PortalJwtFilter;

import java.util.List;

/**
 * SecurityConfig — CHANGE: registered ApiKeyAuthFilter, closing the "API
 * keys exist in the DB but won't authenticate anything" gap flagged in
 * PublicApiController's own deployment note. No new permitAll() entry —
 * see ApiKeyAuthFilter's class javadoc for why a valid API key doesn't
 * need one (it's a real credential, authenticated by the filter itself,
 * same posture as GuardJwtFilter for /api/v1/guard/**). Everything else
 * below is unchanged from the original.
 * <p>
 * FIX: backlog 3.4 — added "/api/v1/hr/portal/auth/**" to permitAll().
 * Without it, the entire employee self-service portal was unreachable:
 * /auth/register and /auth/login both fell through to
 * .anyRequest().authenticated() and rejected every request with 401/403
 * before HrEmployeePortalAuthService ever ran, since there's no JWT to
 * present at registration/login time by definition. Confirmed missing on
 * two separate direct inspections before this fix.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity  // WHY? Enables @PreAuthorize on controller methods
@RequiredArgsConstructor
public class SecurityConfig {

    private final RateLimitFilter rateLimitFilter;
    private final JwtAuthFilter jwtAuthFilter;
    private final AdminJwtFilter adminJwtFilter;
    private final GuardJwtFilter guardJwtFilter;
    // NEW: closes the "client portal" gap. No import needed —
    // PortalJwtFilter lives in this same shared package.
    private final PortalJwtFilter portalJwtFilter;
    // NEW: closes the "API keys exist in the DB but won't authenticate"
    // gap flagged in PublicApiController's own deployment note.
    private final ApiKeyAuthFilter apiKeyAuthFilter;
    private final za.co.handyflow.platform.apikeys.infrastructure.PlatformApiKeyAuthFilter platformApiKeyAuthFilter;
    private final IdempotencyKeyFilter idempotencyKeyFilter;


    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                // WHY disable CSRF?
                // CSRF attacks target session-based auth (cookies).
                // We use stateless JWT — no sessions, so CSRF doesn't apply.
                .csrf(AbstractHttpConfigurer::disable)

                // WHY STATELESS?
                // JWT is self-contained — server doesn't store session state.
                // This is what makes our API scalable — any server instance
                // can validate any request without shared session storage.
                .sessionManagement( session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Public endpoints — no JWT required
                        .requestMatchers(
                                "/api/v1/auth/**",
                                "/actuator/health",
                                "/actuator/info",
                                // WHY these paths? SpringDoc serves UI at /swagger-ui
                                // and the OpenAPI JSON spec at /v3/api-docs
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/v3/api-docs",
                                "/api/v1/creative/approve/**",   // public proof approval — no login required
                                "/api/v1/desk/portal/**",
                                "/api/v1/marketing/unsubscribe/**",
                                // Marketing public surfaces — each is protected by its own token / signature / shared secret:
                                "/api/v1/marketing/public/**",    // double opt-in forms, confirm, preferences (token-based)
                                "/api/v1/marketing/webhooks/**",  // provider callbacks (SES SNS signature, SendGrid ECDSA, X-Webhook-Secret)
                                "/api/v1/marketing/track/**",     // open pixel + click redirect from recipients' mail clients
                                "/api/v1/recruiter/careers/**",
                                "/api/v1/recruiter/portal/**",
                                "/api/v1/admin/auth/login",
                                "/api/v1/admin/auth/verify-totp",
                                // totp/setup, totp/confirm and password are NOT public: they need the token of that sign-in step (AdminJwtFilter).
                                "/api/v1/portal/**",
                                // NEW: closes the "client portal" gap —
                                // only /auth/** is public (register,
                                // login). Everything else under
                                // /api/v1/accountant/portal/** falls
                                // through to .anyRequest().authenticated(),
                                // satisfied by portalJwtFilter below.
                                "/api/v1/accountant/portal/auth/**",
                                "/api/v1/auth/guard/**",   // guard login — no tenant JWT required
                                "/api/v1/security/cameras/motion-webhook",   // camera webhook — auth via webhookSecret, not JWT
                                "/webjars/**",           // ← SpringDoc needs this
                                "/swagger-resources/**",  // ← SpringDoc needs this
                                "/api/v1/payroll-bureau/portal/auth/**",
                                // FIX: backlog 3.4 — employee self-service
                                // portal. Same convention as every other
                                // portal in this list: only /auth/** is
                                // public; everything else under
                                // /api/v1/hr/portal/** falls through to
                                // .anyRequest().authenticated(), satisfied
                                // by portalJwtFilter (already registered
                                // below, already generic — matches any
                                // path containing "/portal/", confirmed
                                // directly from that filter's own
                                // shouldNotFilter()).
                                "/api/v1/hr/portal/auth/**",
                                // FIX: four fully-built client portals —
                                // Warehousing, Training Provider,
                                // Facilities Management, Recruitment
                                // Agency — were completely unusable.
                                // Confirmed directly: none of their
                                // /portal/auth/register or /auth/login
                                // paths were anywhere in this permitAll()
                                // list, so a brand-new user (who by
                                // definition has no JWT yet) hit
                                // .anyRequest().authenticated() and was
                                // rejected before any of these
                                // controllers ever ran — same class of
                                // bug as the identity invitation-accept
                                // fix below, just never caught for these
                                // four because nothing exercised the
                                // full login flow end-to-end. Same narrow
                                // /portal/auth/** scoping convention as
                                // every other portal above.
                                "/api/v1/warehousing/portal/auth/**",
                                // Supplier portal (RFQ quotations): only /auth/** is public; /api/v1/supplier/portal/** needs the portal token.
                                "/api/v1/supplier/portal/auth/**",
                                "/api/v1/fuel/portal/auth/**",
                                "/api/v1/training-provider/portal/auth/**",
                                "/api/v1/training-provider/portal/learner/auth/**",
                                "/api/v1/facilitiesmanagement/portal/auth/**",
                                "/api/v1/compliance-services/portal/auth/**",
                                "/api/v1/recruitment-agency/portal/auth/**",
                                // A candidate answers an interview from the link in their email or text; the secret in the link is the credential.
                                "/api/v1/recruitment-agency/public/interview-reply/**",
                                // FIX (Property tenant portal): added
                                // proactively as part of building this
                                // portal, not discovered broken after
                                // the fact — same narrow /portal/auth/**
                                // convention as every entry above.
                                "/api/v1/property/portal/auth/**",
                                // Projects client portal (patch 0573): named client logins on the shared portal_users
                                // identity. Only /auth/** is public; /portal/me/** needs the portal JWT.
                                "/api/v1/project-client/portal/auth/**",
                                // Bookkeeping and Legal Practice client portals (patches 0574, 0576): their sign-in and invite
                                // endpoints were not public, so a client could never log in. Only /auth/** is open; the data
                                // endpoints still need the portal JWT.
                                "/api/v1/bookkeeping/portal/auth/**",
                                "/api/v1/legal-practice/portal/auth/**",
                                // External auditor portal: register (via invite token) and login were not public, so no auditor could
                                // ever sign in. Only /auth/** is open; the data endpoints still need the portal JWT.
                                "/api/v1/auditor/portal/auth/**",
                                // Collections Agency and Booking Agency client portals: same gap as the auditor portal above.
                                "/api/v1/collections-agency/portal/auth/**",
                                "/api/v1/booking-agency/portal/auth/**",
                                // FIX (identity module modernization): the
                                // main-app team-invitation flow was
                                // completely unreachable. UserController's
                                // acceptInvitation() and validateToken()
                                // are both explicitly documented as
                                // "public — no auth required" (a new user
                                // has no JWT to present by definition —
                                // same shape as every portal's own
                                // register/login above), and
                                // AcceptInvitePage.tsx calls both with no
                                // Authorization header. Neither path was
                                // ever added here, so both fell through to
                                // .anyRequest().authenticated() and were
                                // rejected before UserController ever ran
                                // — confirmed directly against
                                // UserController's mappings, not assumed.
                                // Scoped narrowly to just these two
                                // GET/POST endpoints (not all of
                                // /api/v1/identity/**, which is rightly
                                // authenticated) — matches the same
                                // narrow-permitAll convention used for
                                // every portal auth path above.
                                "/api/v1/identity/invitations/accept",
                                "/api/v1/identity/invitations/validate/**",
                                // Clinic Document Studio (patch 0193, CLINIC-DEC-025): anyone holding an issued document may check
                                // it is genuine. POST only, exact path, rate limited in RateLimitFilter; it answers with
                                // authenticity data and never a patient or clinical detail.
                                "/api/v1/public/clinic/document-verification",
                                // Fleet telematics ingest: called by a provider's system with no login. Authenticated by the per-company
                                // X-Telematics-Key header inside the service (unknown, missing or revoked key gets 401); rate limited in RateLimitFilter.
                                "/api/v1/fleet/telematics/ingest",
                                // Fuel pump/POS shift import: called by a sender's system with no login. Authenticated by the per-company
                                // X-Fuel-Import-Key header inside the service (unknown, missing or revoked key gets 401); it only stages a
                                // shift for review; rate limited in RateLimitFilter.
                                "/api/v1/fuel/import/pos-shifts",
                                // Fuel live transactions (sales, refunds, voids): same key and rules as pos-shifts; they are only stored against their shift for review.
                                "/api/v1/fuel/import/pos-transactions",
                                // Fuel tank-gauge feed: same key and same rules as the pos-shifts import; it only stages a reading for review.
                                "/api/v1/fuel/import/tank-gauges",
                                // CRM lead capture: called by a website form or another system with no login. Authenticated by the X-Crm-Key header
                                // inside the service (unknown, missing or revoked key gets 401); rate limited in RateLimitFilter.
                                "/api/v1/public/crm/leads",
                                // Projects client portal: opened by a client from an emailed link, with no login. The opaque token IS the
                                // credential and is checked (format, rate limit per IP, enabled, not expired) inside ProjectPortalService.resolve()
                                // on every request, including the file download. Without this line the page answered 401 to every client.
                                "/api/public/projects/portal/**",
                                // Secure Document Access Engine (secureaccess), used by every module: recipients and collaborators open
                                // an emailed link with no login. The link token is the credential but never enough alone: every call
                                // except the code request needs the session from confirming an emailed one-time code, and every document
                                // request is re-checked with the owning module. Rate limited per IP and per link inside the services.
                                "/api/public/access/**",
                                // Insurance broker private link (INS-14): the 256-bit secret in the address is the credential, hashed in the database, rate limited per IP, expiring and revocable.
                                "/api/public/insurance-broker/**",
                                // Insurance Brokerage client link (InsBrokClientPortalController): a client's private, read-only page. The 256-bit secret in the address is the
                                // credential, hashed in the database, expiring and revocable; rate limited per IP here and in RateLimitFilter.
                                "/api/public/brokerage-client/**",
                                // Contract signing links (PublicSigningController): opened by an external signer with no login. The HMAC token is
                                // checked against its stored hash on every request; rate limited per IP and token in PublicSigningRateLimiter.
                                "/api/v1/sign/**",
                                // Contract negotiation links (PublicNegotiationController): opened by a counterparty with no login. The link token is
                                // checked against its stored hash and every data request also needs the session from confirming a one-time code;
                                // rate limited per IP and per link in PublicSigningRateLimiter.
                                "/api/v1/negotiate/**",
                                // Contract verification (PublicContractVerificationController): anyone holding a contract PDF enters the code
                                // printed on its certificate. POST only, exact path, rate limited per IP; answers with status and fingerprint only.
                                "/api/v1/public/contracts/verify",
                                // Online booking (PublicBookingsController): a business's public booking page and a customer's private manage link.
                                // The page address names the business, the link key names the booking; both are rate limited per IP in
                                // RateLimitFilter, per email and per business in BookingOnlineService.
                                "/api/v1/public/online-booking/**",
                                "/api/v1/public/booking-manage/**",
                                // Audit practice confirmation link (ConfirmationLinkController): the other party answers with no login; the one-time
                                // link token is the credential and every failure says the same thing. Added in 0622, dropped by mistake in 27cc1b8b9,
                                // restored in 0922. Rate limited per client in RateLimitFilter.
                                "/api/v1/audit-practice/public/confirmations/**",
                                // Debt collection provider callbacks (WebhookReceiverController): the URL token picks the endpoint and the HMAC
                                // signature proves the sender. Rate limited per client in RateLimitFilter.
                                "/api/v1/debtcollection/webhooks/**",
                                // Payment notifications (PaymentEventPublicController, patch 1017): the token in the address picks the endpoint and the
                                // signature proves the sender. Answers 404 to everything unless handyflow.payment-events.public-enabled is true.
                                // Rate limited per client in RateLimitFilter.
                                "/api/v1/public/payment-events/**",
                                // Notifications of HandyFlow's own payment provider. The signature proves the sender; 404 while no provider is chosen.
                                "/api/v1/public/provider-payments/**"
                        ).permitAll()
                        // Module names and list prices, read by the sign-up page before anyone has an account. These exact GETs only.
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/v1/billing/modules", "/api/v1/billing/catalogue").permitAll()
                        // The sign-up page: what it offers, and signing up. Reading the current terms and privacy policy. These exact calls only; the setup
                        // checklist and accepting a document need a signed-in person. Signing up is limited to 5 an hour in RateLimitFilter.
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/v1/onboarding/options", "/api/v1/legal/documents").permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/v1/onboarding/registrations").permitAll()
                        // A phone of a field worker registers with the one-time code of a supervisor; limited to 5 tries in 15 minutes in RateLimitFilter.
                        .requestMatchers(org.springframework.http.HttpMethod.POST, "/api/v1/devices/activate").permitAll()
                        // The ZIP with all data of a company: the code in the link is made for a signed-in owner and works for five minutes.
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/v1/public/company-exports/*").permitAll()
                        .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/v1/public/measure-reports/*").permitAll()
                        // Everything else requires authentication
                        .anyRequest().authenticated()
                )

                // Insert our JWT filter BEFORE Spring's default auth filter
                .addFilterBefore(adminJwtFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(guardJwtFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(portalJwtFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(apiKeyAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(platformApiKeyAuthFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(rateLimitFilter, AdminJwtFilter.class)   // CHANGED: anchored
                // to a specific
                // custom filter,
                // not shared with
                // the others
                .addFilterAfter(idempotencyKeyFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        // WHY BCrypt?
        // BCrypt automatically salts passwords — same password hashes differently
        // each time. This defeats rainbow table attacks.
        // Strength 12 = 2^12 iterations — slow enough to deter brute force,
        // fast enough for real users (~300ms per hash).
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public AuthenticationManager authenticationManager(
            AuthenticationConfiguration config) throws Exception {
        return config.getAuthenticationManager();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of("http://localhost:5173",
                "http://localhost:5174" ));
        // FIX: PATCH was missing from this list. This is the actual root
        // cause behind every "PATCH triggers a CORS failure, switch to PUT"
        // workaround that's been found and reverted across this codebase
        // (earthmoving, fleet, and possibly others not yet audited) — none
        // of those workarounds could ever have fixed the real problem,
        // because the real problem was always here: the browser's preflight
        // OPTIONS request checks this exact list before the real PATCH
        // request is ever sent, and PATCH was never on it.
        config.setAllowedMethods(List.of("GET","POST","PUT","PATCH","DELETE","OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        // A browser hides other headers from a page on another origin. Same package: RequestReferenceFilter.
        config.setExposedHeaders(List.of(RequestReferenceFilter.HEADER));
        config.setAllowCredentials(true);
        return new UrlBasedCorsConfigurationSource() {{
            registerCorsConfiguration("/**", config);
        }};
    }


}