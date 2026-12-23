package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** A named reviewer can read a report without being on the engagement, so they must be able to comment on it the same way. */
class AuditReportCommentAccessTest {

    private static final String CTRL = "src/main/java/za/co/handyflow/platform/internalaudit/api/AuditReportController.java";
    private static final String SVC = "src/main/java/za/co/handyflow/platform/internalaudit/application/internal/AuditReportService.java";

    private static String method(String s, String sig) {
        int i = s.indexOf(sig); assertThat(i > 0).isTrue();
        return s.substring(i, s.indexOf("\n    }", i));
    }

    @Test void readingAndCommentingUseTheSameEngagementRule() throws Exception {
        String s = Files.readString(Path.of(CTRL));
        String get = method(s, "ResponseEntity<ApiResponse<View>> get(");
        String raise = method(s, "ResponseEntity<ApiResponse<View>> raise(");
        assertThat(get.contains("if (actor(auth).manager()) access.requireFor(EngagementAccess.Kind.REPORT, id);")).isTrue();
        assertThat(raise.contains("if (actor(auth).manager()) access.requireFor(EngagementAccess.Kind.REPORT, id);")).isTrue();
        assertThat(raise.replace("if (actor(auth).manager()) access.requireFor", "").contains("access.requireFor")).isFalse();
    }

    @Test void theServiceStillLimitsCommentsToReviewersAndManagersInFactualReview() throws Exception {
        String s = Files.readString(Path.of(SVC));
        String raise = method(s, "public View raiseItem(");
        assertThat(raise.contains("if (!reviewer && !actor.manager()) throw new ResourceNotFoundException")).isTrue();
        assertThat(raise.contains("\"FACTUAL_REVIEW\".equals(r.getStatus())")).isTrue();
        assertThat(raise.contains("findByTenantIdAndReportIdAndKindAndUserId(t, id, \"REVIEWER\", actor.userId())")).isTrue();
    }

    @Test void everyOtherReportActionStillChecksTheEngagement() throws Exception {
        String s = Files.readString(Path.of(CTRL));
        for (String m : new String[]{"newVersion(", "editSection(", "addPerson(", "removePerson(", "start(", "respond(", "close(", "reopen(", "issue("})
            assertThat(method(s, "ResponseEntity<ApiResponse<View>> " + m).contains("access.requireFor(EngagementAccess.Kind.REPORT, id)")).isTrue();
    }
}
