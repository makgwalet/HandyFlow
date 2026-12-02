package za.co.handyflow.platform.desk.domain.model;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DeskVisibilitySqlTest {

    @Test
    void placeholdersMatchTheArguments() {
        long marks = DeskVisibilitySql.PREDICATE.chars().filter(c -> c == '?').count();
        assertThat(marks).isEqualTo(DeskVisibilitySql.PLACEHOLDERS);
        assertThat(DeskVisibilitySql.args(true, false, UUID.randomUUID())).hasSize(DeskVisibilitySql.PLACEHOLDERS);
    }

    @Test
    void ordinaryAndConfidentialBranchesGetTheirOwnPermissionFlag() {
        UUID u = UUID.randomUUID();
        Object[] a = DeskVisibilitySql.args(true, false, u);
        assertThat(a[0]).isEqualTo(true);   // view-all opens ordinary tickets
        assertThat(a[5]).isEqualTo(false);  // but not confidential ones
        assertThat(a[1]).isEqualTo(u);
        assertThat(a[9]).isEqualTo(u);
    }

    @Test
    void sameRulesAsTheRepositoryQuery() {
        assertThat(DeskVisibilitySql.PREDICATE)
                .contains("t.restricted = FALSE").contains("t.restricted = TRUE")
                .contains("t.created_by").contains("t.assigned_to").contains("t.approver_id")
                .contains("desk_team_members").contains("desk_ticket_access");
    }
}
