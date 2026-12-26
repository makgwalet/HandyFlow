package za.co.handyflow.platform.identity.verified;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.identity.verified.VerifiedEmailPaths.Action;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** Every address that looks like sending something to someone is either held back for an unverified person, or listed as one that does not. */
class VerifiedEmailPathsTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform");
    private static final Pattern BASE = Pattern.compile("@RequestMapping\\((?:value\\s*=\\s*)?\"([^\"]*)\""), POST = Pattern.compile("@(?:Post|Put)Mapping\\((?:value\\s*=\\s*)?\"([^\"]*)\"");
    private static final Pattern SENDS = Pattern.compile("/(send|resend|email|issue|invite|send-[a-z-]+|retry)$");

    private static Set<String> addresses() throws IOException {
        Set<String> out = new TreeSet<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path f : files.filter(p -> p.toString().endsWith("Controller.java")).toList()) {
                String s = Files.readString(f);
                Matcher b = BASE.matcher(s), m = POST.matcher(s);
                String base = b.find() ? b.group(1) : "";
                while (m.find()) out.add((base + m.group(1)).replaceAll("\\{[^}]+}", "{}"));
            }
        }
        return out;
    }

    private static Optional<Action> of(String address) { return VerifiedEmailPaths.of("POST", address.replace("{}", "7d1f0c1e")); }

    @Test @DisplayName("Nothing that sends was forgotten")
    void complete() throws IOException {
        Set<String> known = Files.readAllLines(Path.of("src/test/resources/security/sends-nothing-to-a-customer.txt")).stream().map(String::trim).filter(l -> !l.isEmpty() && !l.startsWith("#")).collect(Collectors.toSet());
        Set<String> looksLikeSending = addresses().stream().filter(a -> SENDS.matcher(a).find()).collect(Collectors.toCollection(TreeSet::new));
        Set<String> undecided = looksLikeSending.stream().filter(a -> of(a).isEmpty() && !known.contains(a)).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(Set.of(), undecided, "Add it to VerifiedEmailPaths, or to sends-nothing-to-a-customer.txt");
        Set<String> gone = known.stream().filter(a -> !looksLikeSending.contains(a)).collect(Collectors.toCollection(TreeSet::new));
        assertEquals(Set.of(), gone, "These no longer exist");
    }

    @Test @DisplayName("Every rule points at an address that exists")
    void noDeadRules() throws IOException {
        Set<String> held = addresses().stream().filter(a -> of(a).isPresent()).collect(Collectors.toCollection(TreeSet::new));
        for (String a : Set.of("/api/v1/invoicing/invoices/{}/send", "/api/v1/invoicing/quotes/{}/send", "/api/v1/identity/users/invite", "/api/v1/billing/card/session", "/api/v1/contracts/{}/send-for-signing", "/api/v1/ap/bills/{}/send-remittance"))
            assertTrue(held.contains(a), a);
        assertTrue(held.size() >= 45, held.size() + " addresses");
    }

    @Test @DisplayName("Looking is never held back, nor is anything else")
    void onlyThose() {
        assertEquals(Optional.of(Action.SEND), VerifiedEmailPaths.of("POST", "/api/v1/invoicing/invoices/1/send/"));
        assertEquals(Optional.empty(), VerifiedEmailPaths.of("GET", "/api/v1/invoicing/invoices/1/send"));
        assertEquals(Optional.empty(), VerifiedEmailPaths.of("POST", "/api/v1/invoicing/invoices"));
        assertEquals(Optional.empty(), VerifiedEmailPaths.of("POST", "/api/v1/identity/me/verification-email"));
        assertEquals(Optional.empty(), VerifiedEmailPaths.of("POST", null));
    }
}
