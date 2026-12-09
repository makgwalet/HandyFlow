package za.co.handyflow.platform.auditor;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Every repository method in the auditor module that reads business data must take the business (tenant) as a parameter, so one business's
 * auditor or staff can never reach another's rows. The few exceptions are listed and each is looked up by something that is already
 * specific (an invite token, a portal user, a request already found for the business). A new method that is not tenant-scoped fails this test.
 * Reads the source (no Spring, no database).
 */
class AuditorRepositoryTenantScopeTest {
    static final Path REPOS = Path.of("src/main/java/za/co/handyflow/platform/auditor/domain/repository");
    static final Pattern METHOD = Pattern.compile("(?m)^\\s*(?:[A-Za-z<>?,. ]+)\\s+([a-zA-Z]+)\\(((?:[^()]|\\([^)]*\\))*)\\);");
    static final List<String> NOT_TENANT_SCOPED = List.of(
            "findByInviteToken",                  // the invite token is unguessable and single use
            "findByPortalUserId",                 // an auditor's own grants, keyed by their account
            "findByRequestIdOrderByCreatedAtAsc"  // comments of a request the caller already found for their business
    );

    @Test
    void everyRepositoryMethodIsScopedToTheBusinessOrAListedException() throws IOException {
        int checked = 0;
        try (Stream<Path> files = Files.list(REPOS)) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = METHOD.matcher(Files.readString(f));
                while (m.find()) {
                    String name = m.group(1), params = m.group(2);
                    checked++;
                    if (NOT_TENANT_SCOPED.contains(name)) continue;
                    assertTrue(params.contains("tenantId"), f.getFileName() + "." + name + " does not take a tenantId");
                }
            }
        }
        assertTrue(checked >= 19, "the scan really looked at the repositories (" + checked + ")");
    }

    @Test
    void theListedExceptionsStillExist() throws IOException {
        StringBuilder all = new StringBuilder();
        try (Stream<Path> files = Files.list(REPOS)) {
            for (Path f : files.toList()) all.append(Files.readString(f));
        }
        for (String name : NOT_TENANT_SCOPED) assertTrue(all.toString().contains(name + "("), name + " is listed but no longer exists; remove it from the list");
    }
}
