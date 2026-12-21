package za.co.handyflow.platform.complianceservices.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.email.CustomerEmail;
import za.co.handyflow.platform.shared.email.CustomerEmail.Brand;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;

import static org.assertj.core.api.Assertions.assertThat;

class CsClientEmailsTest {

    private static final Brand BRAND = new Brand("Dube Accounting", "#1B3A6B", null, "", null, "");

    private static String html(Content c) { return CustomerEmail.html(BRAND, c); }

    @Test
    void inviteNamesThePracticeNotTheProduct() {
        Content c = CsClientEmails.invite("Dube Accounting", "Acme (Pty) Ltd", "https://app.test/compliance-services/portal/auth/accept-invite?token=abc");
        String h = html(c);
        assertThat(h).contains("Dube Accounting has invited you").contains("Acme (Pty) Ltd").contains("Set up your access").contains("accept-invite?token=abc");
        assertThat(h).doesNotContain("Compliance Services has invited");
        assertThat(CsClientEmails.inviteSubject("Dube Accounting")).isEqualTo("Dube Accounting: your client portal");
    }

    @Test
    void unknownPracticeGetsAPlainFallbackName() {
        assertThat(CsClientEmails.inviteSubject(null)).startsWith("Your compliance adviser");
        assertThat(html(CsClientEmails.invite(" ", null, "https://x.test/a"))).contains("your company");
    }

    @Test
    void resetSaysFifteenMinutesAndGreetsThePerson() {
        String h = html(CsClientEmails.reset("Dube Accounting", "Naledi", "https://app.test/r?token=t"));
        assertThat(h).contains("Hello Naledi,").contains("15 minutes").contains("Choose a new password");
    }

    @Test
    void replyEmailDoesNotRevealWhatTheReplySaysAndLinksToThePortal() {
        String h = html(CsClientEmails.replied("Dube Accounting", "Naledi", "VAT question", "https://app.test/compliance-services/portal/home"));
        assertThat(h).contains("VAT question").contains("not in this email").contains("portal/home");
    }

    @Test
    void tenderEmailNamesTheTenderAndHasAButton() {
        String h = html(CsClientEmails.tender("Dube Accounting", null, "CT-0007", "Roads upgrade", "https://app.test/compliance-services/portal/home"));
        assertThat(h).contains("CT-0007 Roads upgrade").contains("Review the tender").contains("Hello,");
    }

    @Test
    void textFromOutsideIsEscaped() {
        String h = html(CsClientEmails.invite("Evil <script>", "A & B", "https://x.test/a"));
        assertThat(h).doesNotContain("<script>").contains("&lt;script&gt;").contains("A &amp; B");
    }
}
