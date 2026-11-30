package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the lifecycle rules are used (the service cannot be built without Spring). */
class CatalogueLifecycleWiringTest {
    private static String svc() throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/catalogue/application/internal/CatalogueService.java"));
    }

    @Test
    void deletingChecksPackagesAndChannelsBeforeAnythingIsChanged() throws Exception {
        String s = svc();
        int del = s.indexOf("public void softDeleteItem");
        assertThat(del).isGreaterThan(0);
        int check = s.indexOf("deleteBlocker(tenantId, item, variants)", del);
        int doIt = s.indexOf("item.softDelete(", del);
        assertThat(check).isGreaterThan(0);
        assertThat(check).isLessThan(doIt);
        assertThat(s).contains("throw new ConflictException(blocker)");
    }

    @Test
    void aResumedParentBringsBackItsVariantsThroughTheSameRules() throws Exception {
        String s = svc();
        assertThat(s).contains("resumeVariants(tenantId, item, from, caller)");
        assertThat(s).contains("LifecycleRules.resumesWithParent(v.getStatus(), parentWas)");
        assertThat(s.substring(s.indexOf("private void resumeVariants"))).contains("NewPriceRules.checkActivation");
    }
}
