package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class CrmMailTest {
    private static String src(String f) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/" + f));
    }

    @Test void buttonIsAnAbsoluteLinkToTheCrmSection() {
        String h = CrmMail.layout("https://app.example.com/", "Two follow-ups", "<p>Hi</p>", "Open follow-ups", "tasks");
        assertThat(h.contains("href=\"https://app.example.com/customers/tasks\"")).isTrue();
        assertThat(h.contains("Open follow-ups")).isTrue();
        assertThat(h.contains("<h2")).isTrue();
        assertThat(h.contains("<p>Hi</p>")).isTrue();
    }

    @Test void headingIsEscapedAndNoButtonWithoutSection() {
        String h = CrmMail.layout("https://x.io", "<script>", "<p>b</p>", "Open", null);
        assertThat(h.contains("<script>")).isFalse();
        assertThat(h.contains("class=\"btn\"")).isFalse();
    }

    @Test void everyCrmEmailUsesTheSharedLayoutAndEscapesNames() throws Exception {
        for (String f : new String[] {"CustomerFollowUpReminderScheduler.java", "CustomerRetentionScheduler.java", "CustomerImportService.java"}) {
            String s = src(f);
            assertThat(s.contains("CrmMail.layout(frontendUrl")).as(f).isTrue();
            assertThat(s.contains("emailService.send(email, subject, html)")).as(f).isFalse();
            assertThat(s.contains("emailService.send(admin.email(), subject, html)")).as(f).isFalse();
        }
        assertThat(src("CustomerImportService.java").contains("escapeHtml(job.getFilename())")).isTrue();
    }
}
