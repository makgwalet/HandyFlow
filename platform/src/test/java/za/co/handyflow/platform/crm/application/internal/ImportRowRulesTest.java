package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.domain.model.LeadSource;

class ImportRowRulesTest {
    @Test
    void aGoodRowHasNoProblem() {
        assertThat(ImportRowRules.problem("Acme", "a@b.co", "+27 11 234 5678", "4820156789", "ok")).isNull();
        assertThat(ImportRowRules.problem("Acme", null, null, null, null)).isNull();
        assertThat(ImportRowRules.problem("Acme", "", "", "", "")).isNull();
    }

    @Test
    void aMissingNameIsRefused() {
        assertThat(ImportRowRules.problem("  ", "a@b.co", null, null, null)).isEqualTo("Name is required");
        assertThat(ImportRowRules.problem(null, null, null, null, null)).isEqualTo("Name is required");
    }

    @Test
    void aBadEmailPhoneOrVatNumberIsNamedInTheReason() {
        assertThat(ImportRowRules.problem("A", "not-an-email", null, null, null)).isEqualTo("Invalid email format: not-an-email");
        assertThat(ImportRowRules.problem("A", null, "abc", null, null)).startsWith("Phone must start with + or 0");
        assertThat(ImportRowRules.problem("A", null, "123456789", null, null)).startsWith("Phone must start with + or 0");
        assertThat(ImportRowRules.problem("A", null, null, "48201567", null)).isEqualTo("SA VAT number must be exactly 10 digits: 48201567");
        assertThat(ImportRowRules.problem("A", null, null, "48201567AB", null)).startsWith("SA VAT number");
    }

    @Test
    void theLengthLimitsMatchTheForm() {
        assertThat(ImportRowRules.problem("x".repeat(256), null, null, null, null)).contains("255");
        assertThat(ImportRowRules.problem("A", null, null, null, "n".repeat(5001))).contains("5000");
    }

    @Test
    void aLeadSourceIsReadWhateverTheSpelling() {
        assertThat(ImportRowRules.source("walk in")).isEqualTo(LeadSource.WALK_IN);
        assertThat(ImportRowRules.source("Walk-In")).isEqualTo(LeadSource.WALK_IN);
        assertThat(ImportRowRules.source("REFERRAL")).isEqualTo(LeadSource.REFERRAL);
        assertThat(ImportRowRules.source("")).isNull();
        assertThat(ImportRowRules.source("billboard")).isNull();
        assertThat(ImportRowRules.unknownSource("billboard")).isTrue();
        assertThat(ImportRowRules.unknownSource("referral")).isFalse();
        assertThat(ImportRowRules.unknownSource(null)).isFalse();
    }

    @Test
    void tagsSplitOnSemicolonsOrPipesAndAreCleaned() {
        assertThat(ImportRowRules.tags(" VIP ; Retail |vip; ;gold")).isEqualTo(List.of("vip", "retail", "gold"));
        assertThat(ImportRowRules.tags(null)).isEqualTo(List.of());
        assertThat(ImportRowRules.tags("x".repeat(51) + ";ok")).isEqualTo(List.of("ok"));
    }

    @Test
    void atMostTwentyTagsAreKept() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 30; i++) sb.append("t").append(i).append(';');
        assertThat(ImportRowRules.tags(sb.toString()).size()).isEqualTo(20);
    }
}
