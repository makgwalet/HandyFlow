package za.co.handyflow.platform.agriculture.domain.rules;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.agriculture.domain.rules.AgFarmAccessRules.Scope;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class AgFarmAccessRulesTest {

    static final UUID A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();

    @Test
    @DisplayName("a user with nothing stored may use every farm, including a null one, and may create farms")
    void unrestrictedByDefault() {
        Scope s = AgFarmAccessRules.fromStored(null, List.of());
        assertThat(s.restricted()).isEqualTo(false);
        assertThat(AgFarmAccessRules.canUse(s, A)).isEqualTo(true);
        assertThat(AgFarmAccessRules.canUse(s, null)).isEqualTo(true);
        assertThat(AgFarmAccessRules.mayCreateFarm(s)).isEqualTo(true);
    }

    @Test
    @DisplayName("an unrestricted flag ignores a leftover farm list")
    void flagOffIgnoresList() {
        Scope s = AgFarmAccessRules.fromStored(false, List.of(A));
        assertThat(s.restricted()).isEqualTo(false);
        assertThat(AgFarmAccessRules.canUse(s, B)).isEqualTo(true);
    }

    @Test
    @DisplayName("a restricted user may use exactly the listed farms, and not a null farm")
    void restrictedUsesTheList() {
        Scope s = AgFarmAccessRules.fromStored(true, List.of(A, B));
        assertThat(AgFarmAccessRules.canUse(s, A)).isEqualTo(true);
        assertThat(AgFarmAccessRules.canUse(s, B)).isEqualTo(true);
        assertThat(AgFarmAccessRules.canUse(s, C)).isEqualTo(false);
        assertThat(AgFarmAccessRules.canUse(s, null)).isEqualTo(false);
    }

    @Test
    @DisplayName("restricted to no farms means no farms, never all")
    void emptyListIsNoFarms() {
        Scope s = AgFarmAccessRules.fromStored(true, List.of());
        assertThat(s.restricted()).isEqualTo(true);
        assertThat(AgFarmAccessRules.canUse(s, A)).isEqualTo(false);
        assertThat(AgFarmAccessRules.filter(s, List.of(A, B), x -> x)).isEmpty();
    }

    @Test
    @DisplayName("a restricted user may not create a farm")
    void restrictedCannotCreateFarms() {
        assertThat(AgFarmAccessRules.mayCreateFarm(AgFarmAccessRules.restrictedTo(List.of(A)))).isEqualTo(false);
    }

    @Test
    @DisplayName("filter keeps the allowed items in their original order")
    void filterKeepsOrder() {
        Scope s = AgFarmAccessRules.restrictedTo(List.of(A, C));
        List<UUID> in = List.of(C, B, A);
        assertThat(AgFarmAccessRules.filter(s, in, x -> x)).isEqualTo(List.of(C, A));
    }

    @Test
    @DisplayName("normalise drops nulls and duplicates")
    void normalise() {
        List<UUID> in = new ArrayList<>(Arrays.asList(A, null, A, B));
        assertThat(AgFarmAccessRules.normalise(in)).hasSize(2);
        assertThat(AgFarmAccessRules.normalise(null)).isEmpty();
    }

    @Test
    @DisplayName("the stored farm list cannot be changed through the scope")
    void scopeIsImmutable() {
        Scope s = AgFarmAccessRules.restrictedTo(List.of(A));
        boolean threw = false;
        try { s.farmIds().add(B); } catch (UnsupportedOperationException e) { threw = true; }
        assertThat(threw).isEqualTo(true);
    }

    @Test
    @DisplayName("a reminder about a farm goes only to people who may use that farm")
    void remindersSkipPeopleLimitedToOtherFarms() {
        Scope all = AgFarmAccessRules.UNRESTRICTED, onlyA = AgFarmAccessRules.restrictedTo(java.util.Set.of(A)), onlyB = AgFarmAccessRules.restrictedTo(java.util.Set.of(B));
        java.util.Map<String, Scope> scopes = java.util.Map.of("admin", all, "aOnly", onlyA, "bOnly", onlyB);
        List<String> people = List.of("admin", "aOnly", "bOnly");
        assertThat(AgFarmAccessRules.thoseWhoMayUse(people, scopes::get, A)).containsExactlyInAnyOrder("admin", "aOnly");
        assertThat(AgFarmAccessRules.thoseWhoMayUse(people, scopes::get, B)).containsExactlyInAnyOrder("admin", "bOnly");
        assertThat(AgFarmAccessRules.thoseWhoMayUse(people, scopes::get, C)).containsExactlyInAnyOrder("admin");
        assertThat(AgFarmAccessRules.thoseWhoMayUse(List.of(), scopes::get, A)).isEmpty();
    }
}
