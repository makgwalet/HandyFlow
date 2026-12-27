package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The large lists have a second address that gives one page: the old address with /page behind it. This reads the controllers and checks that the new address
 * asks for exactly the right that the old one asks for, and for the same module.
 */
class PagedListsTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform");
    private static final Pattern GET = Pattern.compile("\\n    @GetMapping(?:\\((?:value\\s*=\\s*)?\"([^\"]*)\"\\))?\\s*\\n");
    private static final Pattern RIGHT = Pattern.compile("@PreAuthorize\\((.+)\\)\\n");
    private static final Pattern MODULE = Pattern.compile("requireModule\\(\"(\\w+)\"\\)|PayrollAccess\\.canReview\\(authentication\\)\\)|if \\(siteId != null\\) site\\(siteId\\)");

    record Address(String file, String path, String text) {
        String right() { Matcher m = RIGHT.matcher(text); return m.find() ? m.group(1) : "none"; }
        List<String> checks() { List<String> out = new ArrayList<>(); Matcher m = MODULE.matcher(text); while (m.find()) out.add(m.group()); return out; }
    }

    @Test @DisplayName("A page asks for the same right and the same module as the list it belongs to")
    void sameRights() throws IOException {
        int found = 0;
        List<String> wrong = new ArrayList<>();
        for (List<Address> controller : controllers()) {
            for (Address page : controller) {
                if (!page.path().endsWith("/page") || !page.text().contains("ListPage<")) continue;
                found++;
                String path = page.path().substring(0, page.path().length() - "/page".length());
                Address list = controller.stream().filter(a -> a.path().equals(path)).findFirst().orElse(null);
                if (list == null) wrong.add(page.file() + " " + page.path() + ": there is no list at " + path);
                else if (!list.right().equals(page.right())) wrong.add(page.file() + " " + page.path() + ": " + page.right() + " instead of " + list.right());
                else if (!list.checks().equals(page.checks())) wrong.add(page.file() + " " + page.path() + ": " + page.checks() + " instead of " + list.checks());
                if (page.right().equals("none")) wrong.add(page.file() + " " + page.path() + " asks for no right");
            }
        }
        assertEquals(List.of(), wrong);
        // With clinic/billing/claims/page, which was there already and gives numbered pages, these are the 40 lists of audit H16.
        assertEquals(39, found);
    }

    @Test @DisplayName("Every page asks for its company, and for nothing that came in as text")
    void onlyTheCompany() throws IOException {
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String s = Files.readString(p);
                if (!s.contains("ListQuery.of(") || p.endsWith("ListQuery.java")) continue;
                Matcher m = Pattern.compile("ListQuery\\.of\\(([^)]*)\\)").matcher(s);
                while (m.find()) assertTrue(m.group(1).matches("\"[a-z_]+\", (tenantId|tenant|t)|[A-Z_a-z.]+, (tenantId|tenant|t)"), p + ": " + m.group());
                assertFalse(Pattern.compile("ListQuery\\.Key\\.\\w+\\((?!\"|e\\))").matcher(s).find(), p + ": a sort expression that is not written in the code");
            }
        }
    }

    private static List<List<Address>> controllers() throws IOException {
        List<List<Address>> out = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAIN)) {
            for (Path p : files.filter(f -> f.toString().endsWith("Controller.java")).toList()) {
                String s = Files.readString(p).replace("\r\n", "\n");
                List<Address> here = new ArrayList<>();
                Matcher m = GET.matcher(s);
                while (m.find()) {
                    int next = s.indexOf("Mapping", m.end());
                    here.add(new Address(p.getFileName().toString(), m.group(1) == null ? "" : m.group(1), s.substring(m.start(), next < 0 ? s.length() : next)));
                }
                out.add(here);
            }
        }
        return out;
    }
}
