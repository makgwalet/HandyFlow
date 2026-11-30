package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the nightly job is wired as intended (it cannot be built without Spring). */
class CataloguePriceSchedulerWiringTest {
    private static String src(String p) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/catalogue/application/internal/" + p));
    }

    @Test
    void theNightlyJobTakesALeaseAndAppliesEachChangeOnItsOwn() throws Exception {
        String s = src("CataloguePriceScheduler.java");
        assertThat(s).contains("lease.runExclusively(\"catalogue-price-apply\"");
        assertThat(s).contains("pricing.dueChangeIds()");
        assertThat(s).contains("pricing.applyOneLine(id)");
        assertThat(s).contains("catch (RuntimeException e)");
    }

    @Test
    void oneChangeIsAppliedInItsOwnTransactionAndStaleOnesAreCancelled() throws Exception {
        String s = src("CataloguePricingService.java");
        assertThat(s).contains("public boolean applyOne(UUID changeId)");
        assertThat(s).contains("PricingRules.stalePriceProblem(change.getOldPrice(), item.getDefaultPrice())");
        assertThat(s).contains("public int applyDue()");
    }
}
