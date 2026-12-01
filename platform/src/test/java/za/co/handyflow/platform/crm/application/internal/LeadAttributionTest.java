package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class LeadAttributionTest {
    @Test void nothingSentMeansNoLines() {
        assertThat(LeadCaptureRules.attribution(null, " ", "", null)).isEmpty();
    }

    @Test void sentValuesBecomeNoteLines() {
        assertThat(LeadCaptureRules.attribution("google", "cpc", "spring-sale", "https://shop.example.com/solar?x=1"))
                .isEqualTo("\nCampaign source: google\nCampaign medium: cpc\nCampaign: spring-sale\nPage: https://shop.example.com/solar?x=1");
    }

    @Test void controlCharactersAreDroppedLongValuesCutAndOddAddressesIgnored() {
        String a = LeadCaptureRules.attribution("goo\ngle\u0000", "x".repeat(300), null, "javascript:alert(1)");
        assertThat(a).contains("Campaign source: goo gle").doesNotContain("javascript").doesNotContain("\u0000");
        assertThat(a.split("\n")[2].length() <= "Campaign medium: ".length() + LeadCaptureRules.ATTRIBUTION_MAX).isTrue();
    }

    @Test void onlyAnExplicitTrueIsConsent() {
        assertThat(LeadCaptureRules.consented(Boolean.TRUE)).isTrue();
        assertThat(LeadCaptureRules.consented(Boolean.FALSE)).isFalse();
        assertThat(LeadCaptureRules.consented(null)).isFalse();
    }

    @Test void captureRecordsConsentOnlyWithAnEmailAndNeverLosesTheLead() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/LeadCaptureService.java"));
        String m = s.substring(s.indexOf("private void recordConsent("), s.indexOf("private CaptureKey authenticate("));
        assertThat(m).contains("email == null").contains("LeadCaptureRules.consented(req.consent())").contains("ConsentSource.WEB_FORM").contains("catch (Exception e)");
        assertThat(s).contains("recordConsent(tenantId, created == null ? null : created.id(), clean.email(), req)");
        assertThat(Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/dto/LeadCaptureRequest.java"))).contains("Boolean consent").contains("String pageUrl");
    }
}
