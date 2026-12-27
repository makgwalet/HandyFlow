package za.co.handyflow.platform.admin.application.internal;

import za.co.handyflow.platform.shared.SupportGate.Hidden;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

/** What a support session may look at. Pure: the addresses of a request go in, the reason to refuse comes out. Whatever is not named here stays closed. */
public final class SupportRules {

    private SupportRules() {}

    /** Not a module of the catalogue: the company's own details, people, roles and settings. */
    public static final String CORE = "core";
    public static final int MOST_MINUTES = 60, LEAST_MINUTES = 5;

    private static final List<String> CORE_PATHS = List.of("/api/v1/identity/", "/api/v1/people/", "/api/v1/org-units/", "/api/v1/settings/", "/api/v1/workers/", "/api/v1/devices/", "/api/v1/organisation/", "/api/v1/billing/",
            "/api/v1/usage/", "/api/v1/onboarding/");
    /** The frame of the web app: menus and names. It holds no records. */
    private static final Set<String> FRAME = Set.of("/api/v1/me/access", "/api/v1/identity/tenants/me", "/api/v1/identity/ui-preferences/me", "/api/v1/identity/ui-preferences", "/api/v1/billing/modules", "/api/v1/billing/modules/mine");

    /** HR is the other way round: only these say nothing about pay. Values about pay in other answers are hidden by name (SupportMask). */
    private static final Pattern HR_WITHOUT_PAY = Pattern.compile("^/api/v1/hr/(employees(/[^/]+(/(onboarding|schedule|manager|leave-balances))?)?|attendance(/.*)?|onboardings?(/.*)?|onboarding-templates(/.*)?|leave-types|role-templates)$");
    private static final Pattern PAY = Pattern.compile("^/api/v1/(payroll-bureau|security/payroll)(/.*)?$");
    private static final Pattern HEALTH = Pattern.compile("^/api/v1/(clinic|hr/(leave-requests|employee-relations|coida|parental-pools|parental-claim-facts)|hr/employees/[^/]+/(leave-requests|leave-statement|medical-scheme|disciplinary|warnings))(/.*)?$");

    private static boolean aboutPay(String path) { return PAY.matcher(path).matches() || path.startsWith("/api/v1/hr/") && !HR_WITHOUT_PAY.matcher(path).matches() && !HEALTH.matcher(path).matches(); }

    /** @param module the module of the address, when it has one */
    public static Optional<String> moduleOf(String path, Optional<String> module) {
        if (module.isPresent()) return module;
        String p = path.endsWith("/") ? path : path + "/";
        return CORE_PATHS.stream().anyMatch(p::startsWith) ? Optional.of(CORE) : Optional.empty();
    }

    public record Refusal(String code, String message) {}

    public static Optional<Refusal> refuse(String method, String path, Optional<String> module, Set<String> allowedModules, Set<Hidden> hidden) {
        if (path.contains("..") || path.contains("//") || path.contains(";") || path.contains("%")) return Optional.of(new Refusal("SUPPORT_MODULE_CLOSED", "This address is not part of this support session."));
        if (!"GET".equals(method)) return Optional.of(new Refusal("SUPPORT_READ_ONLY", "A support session can look and not change anything."));
        if (FRAME.contains(path)) return Optional.empty();
        String of = moduleOf(path, module).orElse(null);
        if (of == null || !allowedModules.contains(of)) return Optional.of(new Refusal("SUPPORT_MODULE_CLOSED", "This part of HandyFlow is not in this support session."));
        if (hidden.contains(Hidden.HEALTH) && HEALTH.matcher(path).matches()) return Optional.of(new Refusal("SUPPORT_HIDDEN", "Health records stay hidden unless the customer allows them."));
        if (hidden.contains(Hidden.PAYROLL) && aboutPay(path)) return Optional.of(new Refusal("SUPPORT_HIDDEN", "Pay stays hidden unless the customer allows it."));
        return Optional.empty();
    }

    public static Set<Hidden> hidden(Set<Hidden> shown) {
        EnumSet<Hidden> h = EnumSet.allOf(Hidden.class);
        h.removeAll(shown);
        return h;
    }

    /** The day that many working days after this one, without weekends and public holidays. */
    public static LocalDate workingDaysAfter(LocalDate day, int days, Set<LocalDate> holidays) {
        LocalDate d = day;
        for (int left = days; left > 0; ) {
            d = d.plusDays(1);
            if (d.getDayOfWeek() != DayOfWeek.SATURDAY && d.getDayOfWeek() != DayOfWeek.SUNDAY && !holidays.contains(d)) left--;
        }
        return d;
    }
}
