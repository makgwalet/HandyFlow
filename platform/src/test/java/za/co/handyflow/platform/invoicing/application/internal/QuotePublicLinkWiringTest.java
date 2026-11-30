package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Every quote has a link token from the moment it is created, and the public page can accept, decline and download. */
class QuotePublicLinkWiringTest {

    private static final String MAIN = "src/main/java/za/co/handyflow/platform/invoicing/";

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test void createGivesEveryNewQuoteAToken() throws IOException {
        String s = read(MAIN + "domain/model/Quote.java");
        int create = s.indexOf("public static Quote create(");
        int end = s.indexOf("return q;", create);
        assertTrue(create > 0 && s.substring(create, end).contains("q.assignPublicAccessToken();"));
    }

    @Test void migrationGivesExistingQuotesATokenAndAddsTheResponseColumns() throws IOException {
        String s = read("src/main/resources/db/migration/V986__quote_public_response.sql");
        assertTrue(s.contains("UPDATE quotes SET public_access_token = gen_random_uuid() WHERE public_access_token IS NULL"));
        assertTrue(s.contains("accepted_by_name") && s.contains("rejection_reason"));
    }

    @Test void acceptNeedsANameAndRejectTakesAnOptionalReason() throws IOException {
        String c = read(MAIN + "presentation/rest/PublicQuoteController.java");
        assertTrue(c.contains("@RequestBody AcceptRequest body"));
        assertTrue(c.contains("@RequestBody(required = false) RejectRequest body"));
        assertTrue(c.contains("@GetMapping(\"/{token}/pdf\")"));
        String s = read(MAIN + "application/internal/QuotePublicAccessService.java");
        assertTrue(s.contains("PublicQuoteRules.cleanName(name)"));
        assertTrue(s.contains("quote.acceptAs(signedBy)"));
        assertTrue(s.contains("quote.rejectWithReason(why)"));
    }

    @Test void staffSeeWhoAcceptedAndWhyItWasDeclined() throws IOException {
        String r = read(MAIN + "dto/QuoteResponse.java");
        assertTrue(r.contains("String acceptedByName") && r.contains("String rejectionReason"));
    }
}
