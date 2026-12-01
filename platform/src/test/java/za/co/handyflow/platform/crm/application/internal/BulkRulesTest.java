package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.dto.BulkCustomerRequest.Action;

class BulkRulesTest {
    private static String problem(Action a, List<UUID> ids, String tag) {
        try { BulkRules.check(a, ids, tag); return null; } catch (IllegalArgumentException e) { return e.getMessage(); }
    }

    @Test void repeatsAndBlanksAreDropped() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        List<UUID> out = BulkRules.check(Action.ASSIGN_OWNER, Arrays.asList(a, null, b, a), null);
        assertThat(out.equals(List.of(a, b))).isTrue();
    }

    @Test void needsAnActionAndSomeCustomers() {
        assertThat("Choose what to do".equals(problem(null, List.of(UUID.randomUUID()), null))).isTrue();
        assertThat("Choose at least one customer".equals(problem(Action.ASSIGN_OWNER, null, null))).isTrue();
        assertThat("Choose at least one customer".equals(problem(Action.ASSIGN_OWNER, new ArrayList<>(), null))).isTrue();
    }

    @Test void atMostTwoHundred() {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < BulkRules.MAX; i++) ids.add(UUID.randomUUID());
        assertThat(problem(Action.ASSIGN_OWNER, ids, null) == null).isTrue();
        ids.add(UUID.randomUUID());
        assertThat(("Change at most " + BulkRules.MAX + " customers at a time").equals(problem(Action.ASSIGN_OWNER, ids, null))).isTrue();
    }

    @Test void tagActionsNeedAValidTag() {
        List<UUID> one = List.of(UUID.randomUUID());
        assertThat("Choose a tag".equals(problem(Action.ADD_TAG, one, " "))).isTrue();
        assertThat("Choose a tag".equals(problem(Action.REMOVE_TAG, one, null))).isTrue();
        assertThat(problem(Action.ADD_TAG, one, "vip") == null).isTrue();
        assertThat(problem(Action.ADD_TAG, one, "bad <tag>") != null).isTrue();
        // taking a tag off is not checked up front; an odd one is reported per customer by the single-customer method
        assertThat(problem(Action.REMOVE_TAG, one, "bad <tag>") == null).isTrue();
    }

    @Test void statusActionNeedsAStatus() {
        List<UUID> one = List.of(UUID.randomUUID());
        try { BulkRules.check(Action.SET_STATUS, one, null, null); assertThat(false).isTrue(); }
        catch (IllegalArgumentException e) { assertThat("Choose a status".equals(e.getMessage())).isTrue(); }
        assertThat(BulkRules.check(Action.SET_STATUS, one, null, za.co.handyflow.platform.crm.domain.model.CustomerStatus.BLOCKED).size() == 1).isTrue();
    }

    @Test void stageActionNeedsAStageAndLostNeedsAReason() {
        List<UUID> one = List.of(UUID.randomUUID());
        var model = "za.co.handyflow.platform.crm.domain.model.";
        try { BulkRules.check(Action.SET_STAGE, one, null, null, null, null); assertThat(false).isTrue(); }
        catch (IllegalArgumentException e) { assertThat("Choose a stage".equals(e.getMessage())).isTrue(); }
        try { BulkRules.check(Action.SET_STAGE, one, null, null, za.co.handyflow.platform.crm.domain.model.LeadStage.LOST, null); assertThat(false).isTrue(); }
        catch (IllegalArgumentException e) { assertThat("Say why they were lost".equals(e.getMessage())).isTrue(); }
        assertThat(BulkRules.check(Action.SET_STAGE, one, null, null, za.co.handyflow.platform.crm.domain.model.LeadStage.WON, null).size() == 1).isTrue();
        assertThat(BulkRules.check(Action.SET_STAGE, one, null, null, za.co.handyflow.platform.crm.domain.model.LeadStage.LOST, za.co.handyflow.platform.crm.domain.model.LostReason.PRICE).size() == 1).isTrue();
        assertThat(model.length() > 0).isTrue();
    }

    @Test void deleteChecksIdsOnly() {
        UUID a = UUID.randomUUID();
        assertThat(BulkRules.checkIds(Arrays.asList(a, null, a)).equals(List.of(a))).isTrue();
        try { BulkRules.checkIds(null); assertThat(false).isTrue(); } catch (IllegalArgumentException e) { assertThat("Choose at least one customer".equals(e.getMessage())).isTrue(); }
        List<UUID> many = new ArrayList<>();
        for (int i = 0; i <= BulkRules.MAX; i++) many.add(UUID.randomUUID());
        try { BulkRules.checkIds(many); assertThat(false).isTrue(); } catch (IllegalArgumentException e) { assertThat(e.getMessage().startsWith("Change at most")).isTrue(); }
    }

    @Test void bulkDeleteNeedsTheDeletePermissionAndUsesTheGuardedDelete() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/crm/";
        String ctl = Files.readString(Path.of(base + "api/CustomerController.java"));
        int i = ctl.indexOf("@PostMapping(\"/bulk/delete\")");
        assertThat(i > 0 && ctl.substring(i, i + 120).contains("hasAuthority('CUSTOMER_DELETE')")).isTrue();
        String svc = Files.readString(Path.of(base + "application/internal/CustomerBulkService.java"));
        assertThat(svc.contains("customerService.softDeleteCustomer(tenantId, id)")).isTrue();
    }

    @Test void serviceDoesNotShareOneTransactionAndEndpointNeedsUpdatePermission() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/crm/";
        String svc = Files.readString(Path.of(base + "application/internal/CustomerBulkService.java"));
        assertThat(svc.contains("@Transactional")).isFalse();
        assertThat(svc.contains("customerService.assignOwner(tenantId, id, req.ownerId())")).isTrue();
        assertThat(svc.contains("customerService.changeStatus(tenantId, id, req.status())")).isTrue();
        assertThat(svc.contains("customerService.changeStage(tenantId, id, req.stage(), req.lostReason(), req.lostNote())")).isTrue();
        String ctl = Files.readString(Path.of(base + "api/CustomerController.java"));
        int i = ctl.indexOf("@PostMapping(\"/bulk\")");
        assertThat(i > 0 && ctl.substring(i, i + 120).contains("hasAuthority('CUSTOMER_UPDATE')")).isTrue();
    }
}
