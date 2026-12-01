package za.co.handyflow.platform.crm.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class RetentionWordingTest {

    @Test void oneAndManyReadCorrectly() {
        assertThat(RetentionWording.expiredIntro(1).startsWith("1 customer has passed")).isTrue();
        assertThat(RetentionWording.expiredIntro(3).startsWith("3 customers have passed")).isTrue();
    }

    @Test void neverTellsStaffToDeleteTheRecord() {
        String all = RetentionWording.expiredIntro(2) + RetentionWording.EXPIRED_CLOSING + RetentionWording.TIMELINE_EXPIRED;
        assertThat(all.contains("delete the record")).isFalse();
        assertThat(all.contains("or delete customer record")).isFalse();
        assertThat(all.contains("erase")).isTrue();
        assertThat(RetentionWording.expiredIntro(2).contains("only hides the record")).isTrue();
    }

    @Test void theSchedulerUsesIt() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/crm/application/internal/CustomerRetentionScheduler.java"));
        assertThat(s.contains("RetentionWording.expiredIntro(items.size())")).isTrue();
        assertThat(s.contains("RetentionWording.TIMELINE_EXPIRED")).isTrue();
        assertThat(s.contains("delete the record")).isFalse();
        assertThat(s.contains("delete customer record")).isFalse();
    }
}
