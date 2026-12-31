package za.co.handyflow.platform.identity.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.identity.domain.model.LoginLockoutRules;
import za.co.handyflow.platform.shared.SettingDefinition;
import za.co.handyflow.platform.shared.SettingDefinition.Choice;
import za.co.handyflow.platform.shared.SettingDefinition.Type;
import za.co.handyflow.platform.shared.SettingsContributor;
import za.co.handyflow.platform.shared.TenantId;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The company's own details and its sign-in rules, kept in tenants and login_lockout_settings. The central lists and tools of the platform's small modules are named here too. */
@Component
@RequiredArgsConstructor
class CompanySettings implements SettingsContributor {

    private static final Set<String> READ = Set.of("USER_READ");
    private static final String WRITE = "SETTINGS_MANAGE";
    private static final Map<String, String> ADDRESS = new LinkedHashMap<>();
    static {
        for (String part : List.of("street", "suburb", "city", "province")) ADDRESS.put("company.address." + part, part);
        ADDRESS.put("company.address.postal_code", "postalCode");
    }
    private static final String TERMS = "Payment due within 30 days of invoice date.";   // the default of the column

    private final TenantService tenants;
    private final LoginLockoutSettingsService signIn;
    private final LoginLockoutService lockout;

    @Override public String module() { return CORE; }
    @Override public String title() { return "Company"; }

    @Override
    public List<Group> groups() {
        var standard = lockout.defaults();
        return List.of(
                new Group("company.profile", "business", "Company details", null, List.of(
                        text("company.name", "Company name", "On every document and email.").must().atMost(255),
                        text("company.vat_number", "VAT number", "Leave it empty if you are not registered.").atMost(20),
                        SettingDefinition.of("company.phone", Type.PHONE, "Phone number", null, null, READ, WRITE).atMost(30))),
                new Group("company.address", "business", "Address", null, List.of(
                        text("company.address.street", "Street", null), text("company.address.suburb", "Suburb", null), text("company.address.city", "City", null),
                        choice("company.address.province", "Province", "Gauteng", "Western Cape", "KwaZulu-Natal", "Eastern Cape", "Limpopo", "Mpumalanga", "North West", "Free State", "Northern Cape"),
                        text("company.address.postal_code", "Postal code", null).atMost(20))),
                new Group("company.bank", "business", "Bank account and terms", "Printed on every invoice and payment request that you send.", List.of(
                        choice("company.bank.name", "Bank", "First National Bank", "Standard Bank", "ABSA", "Nedbank", "Capitec Bank", "African Bank", "Investec", "Bidvest Bank", "TymeBank"),
                        text("company.bank.account", "Account number", null).atMost(50), text("company.bank.branch", "Branch code", null).atMost(20),
                        SettingDefinition.of("company.payment_terms", Type.LONG_TEXT, "Payment terms", null, TERMS, READ, WRITE).atMost(1000))),
                new Group("company.billing_contact", "business", "Who gets HandyFlow's invoices", "Invoices, receipts and notices about your subscription go here. Leave it empty to use the company's email address.", List.of(
                        text("company.billing.name", "Name", null).atMost(150), SettingDefinition.of("company.billing.email", Type.EMAIL, "Email", null, null, READ, WRITE),
                        SettingDefinition.of("company.billing.phone", Type.PHONE, "Phone number", null, null, READ, WRITE).atMost(30))),
                new Group("security.sign_in", "security", "Sign-in protection", "After that many wrong passwords in a row, signing in waits, whatever password is then tried. The wait ends by itself.", List.of(
                        SettingDefinition.of("security.sign_in.attempts", Type.WHOLE, "Wrong passwords allowed", null, standard.attempts(), Set.of(), WRITE).must()
                                .between(LoginLockoutRules.MIN_ATTEMPTS, LoginLockoutRules.MAX_ATTEMPTS).withReason(),
                        SettingDefinition.of("security.sign_in.minutes", Type.WHOLE, "Time to wait", null, standard.minutes(), Set.of(), WRITE).must()
                                .between(LoginLockoutRules.MIN_MINUTES, LoginLockoutRules.MAX_MINUTES).in("minutes").withReason())));
    }

    @Override
    public List<Panel> panels() {
        return List.of(
                new Panel("company.logo", "business", "Logo", "Printed on your quotes and invoices.", "LOGO", Set.of(WRITE)),
                new Panel("company.entities", "structure", "Legal entities and business units", null, "ENTITIES", Set.of("ENTITY_READ")),
                new Panel("company.automatic_approvals", "security", "Documents without an approval rule", null, "AUTOMATIC_APPROVALS", Set.of("APPROVALS_MANAGE")),
                new Panel("company.api_keys", "integrations", "API keys for other systems", null, "API_KEYS", Set.of("PLATFORM_API_KEYS_MANAGE")),
                new Panel("company.payment_events", "integrations", "Payment notifications", null, "PAYMENT_EVENTS", Set.of("PAYMENT_EVENTS_MANAGE")));
    }

    @Override
    public Map<String, Object> read(TenantId tenant) {
        TenantDetails t = tenants.getTenantDetails(tenant);
        Map<String, Object> out = new HashMap<>();
        out.put("company.name", t.companyName()); out.put("company.vat_number", t.vatNumber()); out.put("company.phone", t.phone());
        ADDRESS.forEach((key, part) -> out.put(key, t.address() == null || t.address().get(part) == null ? null : String.valueOf(t.address().get(part))));
        out.put("company.bank.name", t.bankName()); out.put("company.bank.account", t.bankAccount()); out.put("company.bank.branch", t.bankBranch()); out.put("company.payment_terms", t.paymentTerms());
        out.put("company.billing.name", t.billingContactName()); out.put("company.billing.email", t.billingEmail()); out.put("company.billing.phone", t.billingPhone());
        var s = signIn.view(tenant);
        out.put("security.sign_in.attempts", s.effectiveAttempts()); out.put("security.sign_in.minutes", s.effectiveMinutes());
        return out;
    }

    @Override
    public void write(Write w) {
        switch (w.group()) {
            case "company.profile" -> tenants.changeSettings(w.tenant(), t -> t.changeDetails(w.text("company.name"), w.text("company.vat_number"), w.text("company.phone")));
            case "company.address" -> {
                Map<String, String> parts = new LinkedHashMap<>();
                ADDRESS.forEach((key, part) -> parts.put(part, w.text(key)));
                tenants.changeSettings(w.tenant(), t -> t.changeAddress(parts));
            }
            case "company.bank" -> tenants.changeSettings(w.tenant(), t -> t.changeBank(w.text("company.bank.name"), w.text("company.bank.account"), w.text("company.bank.branch"), w.text("company.payment_terms")));
            case "company.billing_contact" -> tenants.changeSettings(w.tenant(), t -> t.updateBillingContact(w.text("company.billing.email"), w.text("company.billing.name"), w.text("company.billing.phone")));
            case "security.sign_in" -> {
                if (w.reset().size() == 2) signIn.useServerSetting(w.tenant(), w.person(), new LoginLockoutSettingsService.Reset(w.reason()));
                else signIn.save(w.tenant(), w.person(), new LoginLockoutSettingsService.Request(w.whole("security.sign_in.attempts"), w.whole("security.sign_in.minutes"), w.reason()));
            }
            default -> throw new IllegalStateException(w.group());
        }
    }

    private static SettingDefinition text(String key, String label, String help) { return SettingDefinition.of(key, Type.TEXT, label, help, null, READ, WRITE); }

    private static SettingDefinition choice(String key, String label, String... values) {
        return SettingDefinition.of(key, Type.CHOICE, label, null, null, READ, WRITE).from(Arrays.stream(values).map(v -> new Choice(v, v)).toArray(Choice[]::new));
    }
}
