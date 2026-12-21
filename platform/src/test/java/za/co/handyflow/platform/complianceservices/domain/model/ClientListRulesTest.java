package za.co.handyflow.platform.complianceservices.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class ClientListRulesTest {

    @Test
    @DisplayName("Search text becomes a lower-case pattern; wildcards the person typed are dropped; blank means no search")
    void like() {
        assertThat(ClientListRules.likePattern("  Mokoena ")).isEqualTo("%mokoena%");
        assertThat(ClientListRules.likePattern("50%_off\\")).isEqualTo("%50off%");
        assertThat(ClientListRules.likePattern("   ")).isNull();
        assertThat(ClientListRules.likePattern("%%")).isNull();
        assertThat(ClientListRules.likePattern(null)).isNull();
    }

    @Test
    @DisplayName("Only ACTIVE and INACTIVE filter by status; ALL and anything else mean every client")
    void status() {
        assertThat(ClientListRules.status("active")).isEqualTo("ACTIVE");
        assertThat(ClientListRules.status(" INACTIVE ")).isEqualTo("INACTIVE");
        assertThat(ClientListRules.status("ALL")).isNull();
        assertThat(ClientListRules.status("")).isNull();
        assertThat(ClientListRules.status(null)).isNull();
        assertThat(ClientListRules.status("DELETED")).isNull();
    }

    @Test
    @DisplayName("A bulk action needs at least one client and at most 200")
    void bulk() {
        assertThat(ClientListRules.bulkProblem(null)).contains("at least one");
        assertThat(ClientListRules.bulkProblem(List.of())).contains("at least one");
        assertThat(ClientListRules.bulkProblem(List.of(UUID.randomUUID()))).isNull();
        List<UUID> many = new ArrayList<>();
        for (int i = 0; i < 201; i++) many.add(UUID.randomUUID());
        assertThat(ClientListRules.bulkProblem(many)).contains("200");
        assertThat(ClientListRules.bulkProblem(many.subList(0, 200))).isNull();
    }
}
