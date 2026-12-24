package za.co.handyflow.platform.clinic.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Clinic money posting (0997): a failed posting shows in Accounting's posting problems; a payment waiting for a bank does not. */
class ClinicMoneyQueueRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/clinic/application/internal/";
    private static String read(String f) throws Exception { return Files.readString(Path.of(ROOT + f)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }
    private static String method(String src, String marker, String stopAt) {
        int at = src.indexOf(marker);
        assertThat(at >= 0).isTrue();
        int next = src.indexOf(stopAt, at + marker.length());
        return src.substring(at, next < 0 ? src.length() : next);
    }

    @Test
    void aWriteOffThatFailsIsQueued() {
        assertThat(MoneyPostingRules.queueWhenFailed("CLAIM_WRITTEN_OFF", false)).isTrue();
    }

    @Test
    void aPaymentStillWaitingForABankIsNotQueued() {
        assertThat(MoneyPostingRules.queueWhenFailed("SCHEME_PAYMENT_RECEIVED", false)).isFalse();
        assertThat(MoneyPostingRules.queueWhenFailed("SCHEME_PAYMENT_REVERSED", false)).isFalse();
    }

    @Test
    void aPaymentWithABankChosenThatFailsIsQueued() {
        assertThat(MoneyPostingRules.queueWhenFailed("SCHEME_PAYMENT_RECEIVED", true)).isTrue();
    }

    @Test
    void theQueueSummaryNamesTheEventAndClaimButNoPerson() {
        UUID c = UUID.fromString("9ecb3dc7-75d4-4e56-b0a2-c95d3c7c584f");
        String s = MoneyPostingRules.queueSummary("CLAIM_WRITTEN_OFF", c);
        assertThat(s.startsWith("Clinic: Claim write-off on claim " + c)).isTrue();
        assertThat(s.contains("(")).isFalse();
    }

    @Test
    void postingGoesThroughTheQueueingCallAndNotThePlainOne() throws Exception {
        String post = method(read("ClinicMoneyPostingService.java"), "public void post(", "public void markFailed");
        assertThat(post.contains("accounting.postOnceOrRecord(")).isTrue();
        assertThat(post.contains("accounting.postOnce(")).isFalse();
        assertThat(post.contains("PostingKeys.of(\"clinic\", \"money-posting\", postingId)")).isTrue();
    }

    @Test
    void aMissingAccountIsQueuedBeforeItIsThrown() throws Exception {
        String post = method(read("ClinicMoneyPostingService.java"), "public void post(", "public void markFailed");
        int queue = post.indexOf("accounting.recordPostingFailure(");
        int thr = post.indexOf("throw new IllegalStateException(blocker)");
        assertThat(queue > 0 && queue < thr).isTrue();
        assertThat(post.contains("MoneyPostingRules.queueWhenFailed(r.type(), bankAccountId != null)")).isTrue();
    }

    @Test
    void everyQueuedFailureUsesTheSameKeyAsThePostSoALaterSuccessClosesIt() throws Exception {
        String src = read("ClinicMoneyPostingService.java");
        String key = "PostingKeys.of(\"clinic\", \"money-posting\", postingId)";
        int n = 0, i = 0;
        while ((i = src.indexOf(key, i)) >= 0) { n++; i += key.length(); }
        assertThat(n).isEqualTo(3); // the blocker, the post itself, and the unexpected-failure queue
    }

    @Test
    void theAutomaticPathQueuesAUnexpectedFailureAfterMarkingItFailed() throws Exception {
        String l = read("ClinicMoneyPostingListener.java");
        int mark = l.indexOf("postings.markFailed(");
        int queue = l.indexOf("postings.queueFailure(");
        assertThat(mark > 0 && queue > mark).isTrue();
        String q = method(read("ClinicMoneyPostingService.java"), "public void queueFailure(", "public void markFailed");
        assertThat(q.contains("accounting.recordUnexpectedPostingFailure(")).isTrue();
        assertThat(q.contains("queueWhenFailed")).isTrue();
    }
}
