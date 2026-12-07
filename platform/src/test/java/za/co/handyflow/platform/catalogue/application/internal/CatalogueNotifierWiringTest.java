package za.co.handyflow.platform.catalogue.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/** Reads the source to check the alerts are wired in (the services cannot be built without Spring). */
class CatalogueNotifierWiringTest {
    private static final String ROOT = "src/main/java/za/co/handyflow/platform/";

    private static String src(String p) throws Exception { return Files.readString(Path.of(ROOT + p)); }

    @Test
    void priceChangesAlertApproversAndTheProposer() throws Exception {
        String s = src("catalogue/application/internal/CataloguePricingService.java");
        assertThat(s).contains("private CatalogueNotifier notifier;");
        assertThat(s).contains("notifier.priceWaiting(tenantId");
        assertThat(s).contains("notifier.priceDecided(tenantId, item.getId(), change.getProposedBy(), true");
        assertThat(s).contains("notifier.priceDecided(tenantId, item.getId(), change.getProposedBy(), false");
    }

    @Test
    void itemApprovalsAlertApproversAndTheRequester() throws Exception {
        String s = src("catalogue/application/internal/CatalogueApprovalService.java");
        assertThat(s).contains("notifier.itemWaiting(tenantId");
        assertThat(s).contains("notifier.itemDecided(tenantId, item.getId(), a.getRequestedBy(), true");
        assertThat(s).contains("notifier.itemDecided(tenantId, item.getId(), a.getRequestedBy(), false");
    }

    @Test
    void approversAreFoundByPermissionWithAFallbackToTheAdmins() throws Exception {
        String s = src("catalogue/application/internal/CatalogueNotifier.java");
        assertThat(s).contains("resolveByPermission(tenantId, permission, MAX_APPROVERS)");
        assertThat(s).contains("resolveTenantAdmins(tenantId)");
        assertThat(s).contains("\"CATALOGUE_PRICE_APPROVE\"");
        assertThat(s).contains("\"CATALOGUE_APPROVE\"");
    }

    @Test
    void theModuleMayUseNotifications() throws Exception {
        assertThat(src("catalogue/package-info.java")).contains("\"notifications\", \"notifications::*\"");
        String types = src("notifications/domain/model/NotificationType.java");
        for (String t : new String[]{"CATALOGUE_PRICE_PENDING", "CATALOGUE_PRICE_DECIDED", "CATALOGUE_ITEM_PENDING", "CATALOGUE_ITEM_DECIDED"})
            assertThat(types).contains(t + "(");
    }

    @Test
    void historyLinesCarryTheActorsName() throws Exception {
        String s = src("catalogue/application/internal/CatalogueService.java");
        assertThat(s).contains("actorNames(tenantId");
        assertThat(s).contains("staffDirectory.resolveUsers(tenantId, ids)");
        assertThat(src("catalogue/dto/CatalogueHistoryResponse.java")).contains("String actorName");
    }
}
