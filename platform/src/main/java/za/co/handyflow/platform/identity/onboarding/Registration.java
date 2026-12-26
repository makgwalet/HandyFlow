package za.co.handyflow.platform.identity.onboarding;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.billing.application.SubscriptionQueryFacade;
import za.co.handyflow.platform.identity.application.internal.AuthService;
import za.co.handyflow.platform.identity.domain.model.Tenant;
import za.co.handyflow.platform.identity.domain.repository.TenantRepository;
import za.co.handyflow.platform.identity.dto.request.RegisterRequest;
import za.co.handyflow.platform.identity.dto.request.RegistrationRequest;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Signing up in one transaction: the company with its kind and size, the owner, which versions of the documents they accepted, which news they want, and the
 * setup checklist. The company and the owner are made by {@link AuthService#register}, as before.
 */
@Service
@RequiredArgsConstructor
public class Registration {

    public static final int MOST_MODULES = 3;

    /** @param suggested keys of modules, best first; never ticked for the person */
    public record BusinessType(String code, String label, List<String> suggested) {}

    public record Channel(String code, String wording) {}

    /** What the sign-up page needs to know before anyone has an account. Prices come from GET /billing/catalogue. */
    public record Options(List<BusinessType> businessTypes, List<String> sizeBands, int mostModules, int trialDays, List<LegalDocuments.Document> documents, List<Channel> marketing) {}

    public record Registered(AuthResponse session, Checklist.View checklist) {}

    private final JdbcTemplate jdbc;
    private final AuthService auth;
    private final TenantRepository tenants;
    private final LegalDocuments legal;
    private final MarketingConsents marketing;
    private final Checklist checklist;
    private final SubscriptionQueryFacade subscriptions;

    @Transactional(readOnly = true)
    public Options options() {
        Map<String, List<String>> suggested = new LinkedHashMap<>();
        jdbc.query("SELECT s.business_type, s.module_key FROM business_type_modules s JOIN module_catalogue c ON c.key = s.module_key AND c.kind = 'SOLD' AND c.active AND c.is_active ORDER BY s.business_type, s.sort_order",
                (rs, i) -> suggested.computeIfAbsent(rs.getString(1), k -> new ArrayList<>()).add(rs.getString(2)));
        List<BusinessType> types = jdbc.query("SELECT code, label FROM business_types ORDER BY sort_order", (rs, i) -> new BusinessType(rs.getString(1), rs.getString(2), suggested.getOrDefault(rs.getString(1), List.of())));
        return new Options(types, SizeBand.codes(), MOST_MODULES, subscriptions.getTrialDays(), legal.current(), MarketingConsents.CHANNELS.stream().map(c -> new Channel(c, MarketingConsents.wording(c))).toList());
    }

    @Transactional
    public Registered register(RegistrationRequest r, String ip) {
        SizeBand band = SizeBand.of(r.sizeBand()).orElseThrow(() -> invalid("Say how many people work here."));
        if (jdbc.queryForList("SELECT 1 FROM business_types WHERE code = ?", Integer.class, r.businessType()).isEmpty()) throw invalid("Choose the kind of business from the list.");
        if (r.password().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) throw invalid("Use 8 to 72 characters for the password.");
        List<String> chosen = modules(r.moduleKeys());
        legal.requireCurrent(r.acceptedDocuments());
        String email = r.email().trim().toLowerCase(Locale.ROOT);
        if (tenants.existsByEmail(email))
            throw new HandyFlowException("There is already a company with this email address. Sign in instead, or use another address.", HttpStatus.CONFLICT, "ACCOUNT_EXISTS");

        // Customers, Catalogue and Invoices come with every company.
        Set<String> all = new LinkedHashSet<>(jdbc.queryForList("SELECT key FROM module_catalogue WHERE kind = 'CORE' ORDER BY sort_order", String.class));
        all.addAll(chosen);
        String[] name = split(r.fullName());
        AuthResponse session = auth.register(new RegisterRequest(r.businessName().trim(), null, name[0], name[1], email, r.password(), blankToNull(r.phone()), r.businessType(), blankToNull(r.promoCode()), List.copyOf(all)));

        Tenant tenant = tenants.findById(session.tenantId()).orElseThrow();
        tenant.recordSizeBand(band.code());
        tenants.flush();   // the rows below refer to the company and the owner
        legal.accept(session.tenantId(), session.userId(), r.acceptedDocuments(), LegalDocuments.Source.REGISTRATION, ip);
        marketing.record(session.tenantId(), session.userId(), r.marketing(), MarketingConsents.Source.REGISTRATION);
        checklist.create(session.tenantId(), band, chosen);
        return new Registered(session, checklist.of(session.tenantId(), session.userId(), session.permissions()));
    }

    /** At most three, each one that is sold today. Refused rather than ignored, so that nobody finds a module missing later. */
    private List<String> modules(List<String> keys) {
        List<String> chosen = keys == null ? List.of() : keys.stream().distinct().toList();
        if (chosen.size() > MOST_MODULES) throw invalid("Choose at most " + MOST_MODULES + " modules. You can add more later.");
        Set<String> sold = Set.copyOf(jdbc.queryForList("SELECT key FROM module_catalogue WHERE kind = 'SOLD' AND active AND is_active", String.class));
        for (String k : chosen) if (!sold.contains(k)) throw invalid("One of the modules is not available. Please choose again.");
        return chosen;
    }

    /** "Thandi Mokoena van Wyk" as "Thandi" and "Mokoena van Wyk". A person with one name has no last name. */
    static String[] split(String fullName) {
        String[] parts = fullName.trim().split("\\s+", 2);
        return new String[]{cut(parts[0]), parts.length > 1 ? cut(parts[1]) : ""};
    }

    private static String cut(String s) { return s.length() > 100 ? s.substring(0, 100) : s; }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static HandyFlowException invalid(String message) { return new HandyFlowException(message, HttpStatus.UNPROCESSABLE_ENTITY, "VALIDATION_FAILED"); }
}
