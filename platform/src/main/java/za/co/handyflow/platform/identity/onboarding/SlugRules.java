package za.co.handyflow.platform.identity.onboarding;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/** The company's name in web addresses. Made by the server; nobody needs it to sign in. Pure. */
public final class SlugRules {

    static final int LONGEST = 60;
    /** Words that would read as a page of HandyFlow itself. */
    private static final Set<String> RESERVED = Set.of("admin", "api", "app", "billing", "handyflow", "help", "login", "mail", "public", "register", "sign", "status", "support", "www");

    private SlugRules() {}

    /** "Café Mokoena & Seuns (Pty) Ltd" gives "cafe-mokoena-and-seuns". Always 3 to 60 characters. */
    public static String from(String businessName) {
        String s = Normalizer.normalize(businessName == null ? "" : businessName, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT)
                .replace("&", " and ").replaceAll("[’'`]", "")
                .replaceAll("\\(?\\bpty\\b\\)?[\\s.]*\\bltd\\b\\.?", " ").replaceAll("\\b(cc|npc|inc)\\b\\.?\\s*$", " ")
                .replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (s.length() > LONGEST) s = s.substring(0, LONGEST).replaceAll("-[^-]*$", "").replaceAll("-+$", "");
        return s.length() < 3 || RESERVED.contains(s) ? (s.isEmpty() ? "company" : "company-" + s) : s;
    }

    /** The name itself, or with the first free number behind it. */
    public static String free(String businessName, Predicate<String> taken) {
        String base = from(businessName);
        if (!taken.test(base)) return base;
        for (int n = 2; n < 1000; n++) if (!taken.test(base + "-" + n)) return base + "-" + n;
        return base + "-" + Long.toString(System.nanoTime(), 36);
    }
}
