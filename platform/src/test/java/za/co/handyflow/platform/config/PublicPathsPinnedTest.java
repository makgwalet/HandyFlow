package za.co.handyflow.platform.config;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Public-by-design endpoints (no login: the link token or a signature is the credential) must be on the public list
 * in SecurityConfig, and the ones that take unauthenticated traffic must be rate limited. Dropping one makes the
 * outside party get 401 and nothing in the build notices: commit 27cc1b8b9 removed the audit practice confirmation
 * link that way. Two rules are checked here:
 * 1. a pinned list of public paths, each must be in SecurityConfig, and its rate limit pattern in RateLimitFilter;
 * 2. any controller whose own comment says it needs a SecurityConfig entry must have its base path there, unless it is
 *    listed in DEFERRED with the reason.
 */
class PublicPathsPinnedTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform");

    /** public list entry -> text that must appear in RateLimitFilter ("" = not rate limited by this filter on purpose). */
    private static final Map<String, String> PINNED = Map.of(
            "/api/v1/onboarding/registrations", "\"/api/v1/onboarding/registrations\"",
            "/api/public/brokerage-client/**", "public/brokerage-client/",
            "/api/v1/audit-practice/public/confirmations/**", "audit-practice/public/confirmations/",
            "/api/v1/debtcollection/webhooks/**", "debtcollection/webhooks/",
            "/api/v1/public/payment-events/**", "public/payment-events/",
            "/api/v1/public/provider-payments/**", "public/provider-payments/",
            "/api/v1/recruitment-agency/public/interview-reply/**", "recruitment-agency/public/interview-reply/",
            "/api/v1/public/online-booking/**", "public/online-booking/",
            "/api/v1/public/booking-manage/**", "public/booking-manage/");

    /** Controllers that say they need a SecurityConfig entry but do not have one yet, and why. */
    private static final Map<String, String> DEFERRED = Map.of(
            "PaymentWebhookController", "inert until a real payment provider adapter exists (only MANUAL today); add the path with the adapter");

    @Test
    void pinnedPublicPathsAreOnTheListAndRateLimited() throws IOException {
        String security = Files.readString(MAIN.resolve("config/SecurityConfig.java"));
        String limits = Files.readString(MAIN.resolve("config/RateLimitFilter.java"));
        List<String> problems = new ArrayList<>();
        PINNED.forEach((path, limitText) -> {
            if (!security.contains("\"" + path + "\"")) problems.add(path + " is not in SecurityConfig permitAll");
            if (!limits.contains(limitText)) problems.add(path + " has no rate limit in RateLimitFilter");
        });
        assertEquals(List.of(), problems);
    }

    @Test
    void controllersThatAskForAPublicEntryHaveOne() throws IOException {
        String security = Files.readString(MAIN.resolve("config/SecurityConfig.java"));
        Pattern marker = Pattern.compile("SECURITY CONFIG (NEEDED|\u2014 REQUIRED|REQUIRED)");
        Pattern base = Pattern.compile("@RequestMapping\\(\"(/[^\"]*)\"\\)");
        List<String> problems = new ArrayList<>();
        int found = 0;
        List<Path> files;
        try (Stream<Path> s = Files.walk(MAIN)) { files = s.filter(p -> p.toString().endsWith("Controller.java")).toList(); }
        for (Path f : files) {
            String t = Files.readString(f);
            if (!marker.matcher(t).find()) continue;
            found++;
            String name = f.getFileName().toString().replace(".java", "");
            if (DEFERRED.containsKey(name)) continue;
            Matcher m = base.matcher(t);
            if (!m.find()) { problems.add(name + ": no base path found"); continue; }
            if (!security.contains("\"" + m.group(1) + "/**\"") && !security.contains("\"" + m.group(1) + "\""))
                problems.add(name + ": " + m.group(1) + " is not in SecurityConfig permitAll");
        }
        assertTrue(found >= 2, "expected to find the controllers that ask for a public entry, found " + found);
        assertEquals(List.of(), problems);
    }

    @Test
    void deferredEntriesStillNeedToBeDeferred() throws IOException {
        // If a deferred path is later added to SecurityConfig, drop it from DEFERRED so the rule checks it again.
        String security = Files.readString(MAIN.resolve("config/SecurityConfig.java"));
        assertTrue(!security.contains("/api/v1/events/payments/webhook"),
                "events payment webhook is now public: remove PaymentWebhookController from DEFERRED");
    }
}
