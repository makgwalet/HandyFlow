package za.co.handyflow.platform.usage;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** The usage snapshot is company-wide, so it is for people who run billing or invite users, not every signed-in person. */
class UsageEndpointGuardTest {

    private static final String SRC = "src/main/java/za/co/handyflow/platform/usage/api/UsageController.java";

    @Test void theSnapshotNeedsABillingOrInviteRight() throws Exception {
        String s = Files.readString(Path.of(SRC));
        assertThat(s.contains("@PreAuthorize(\"hasAnyAuthority('BILLING_READ','BILLING_MANAGE','USER_INVITE')\")")).isTrue();
        assertThat(s.contains("isAuthenticated()")).isFalse();
        assertThat(s.contains("permitAll")).isFalse();
    }

    @Test void everyEndpointInTheControllerIsGuarded() throws Exception {
        String s = Files.readString(Path.of(SRC));
        int maps = s.split("@(Get|Post|Put|Delete|Patch)Mapping", -1).length - 1;
        int guards = s.split("@PreAuthorize", -1).length - 1;
        assertThat(maps).isEqualTo(1);
        assertThat(guards).isEqualTo(maps);
    }
}
