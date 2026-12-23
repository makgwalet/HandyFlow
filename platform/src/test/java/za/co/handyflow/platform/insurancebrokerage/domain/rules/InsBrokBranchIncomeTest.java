package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.IncomeFact;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.IncomeRow;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InsBrokBranchIncomeTest {
    private static final UUID C1 = new UUID(0, 1), C2 = new UUID(0, 2), C3 = new UUID(0, 3), B1 = new UUID(9, 1), B2 = new UUID(9, 2);
    private static IncomeFact f(UUID c, String kind, String amt) { return new IncomeFact(c, null, null, kind, new BigDecimal(amt)); }
    private static BigDecimal total(IncomeRow r, String kind) { return r.totals().get(kind); }
    private static IncomeRow row(List<IncomeRow> rows, UUID key) { return rows.stream().filter(r -> java.util.Objects.equals(r.key(), key)).findFirst().orElse(null); }

    @Test void factsAreGroupedByTheirClientsBranchAndNothingIsLost() {
        Map<UUID, UUID> m = new HashMap<>(); m.put(C1, B1); m.put(C2, B1); m.put(C3, B2);
        List<IncomeFact> facts = List.of(f(C1, "FEE_CHARGED", "100.00"), f(C2, "FEE_CHARGED", "50.50"), f(C3, "FEE_CHARGED", "10.00"), f(C1, "CLAWBACK", "20.00"));
        List<IncomeRow> rows = InsBrokRules.incomeRollupByBranch(facts, m);
        assertThat(rows.size()).isEqualTo(2);
        assertThat(total(row(rows, B1), "FEE_CHARGED").compareTo(new BigDecimal("150.50")) == 0).isTrue();
        assertThat(total(row(rows, B1), "CLAWBACK").compareTo(new BigDecimal("20.00")) == 0).isTrue();
        assertThat(total(row(rows, B2), "FEE_CHARGED").compareTo(new BigDecimal("10.00")) == 0).isTrue();
        BigDecimal sum = rows.stream().map(r -> total(r, "FEE_CHARGED")).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(sum.compareTo(InsBrokRules.incomeTotals(facts).get("FEE_CHARGED")) == 0).isTrue();
    }
    @Test void clientsWithoutABranchAndFactsWithoutAClientLandUnderNone() {
        Map<UUID, UUID> m = Map.of(C1, B1);
        List<IncomeFact> facts = List.of(f(C1, "FEE_PAID", "5.00"), f(C2, "FEE_PAID", "7.00"), f(null, "INSURER_UNMATCHED", "3.00"));
        List<IncomeRow> rows = InsBrokRules.incomeRollupByBranch(facts, m);
        IncomeRow none = row(rows, null);
        assertThat(none != null).isTrue();
        assertThat(total(none, "FEE_PAID").compareTo(new BigDecimal("7.00")) == 0).isTrue();
        assertThat(total(none, "INSURER_UNMATCHED").compareTo(new BigDecimal("3.00")) == 0).isTrue();
    }
    @Test void aMissingMapPutsEverythingUnderNoneAndUnknownKindsAreIgnored() {
        List<IncomeRow> rows = InsBrokRules.incomeRollupByBranch(List.of(f(C1, "FEE_PAID", "5.00"), f(C1, "NOT_A_KIND", "9.00")), null);
        assertThat(rows.size()).isEqualTo(1);
        assertThat(rows.get(0).key() == null).isTrue();
        assertThat(total(rows.get(0), "FEE_PAID").compareTo(new BigDecimal("5.00")) == 0).isTrue();
    }
    @Test void biggestBranchComesFirst() {
        Map<UUID, UUID> m = Map.of(C1, B1, C2, B2);
        List<IncomeRow> rows = InsBrokRules.incomeRollupByBranch(List.of(f(C1, "FEE_PAID", "5.00"), f(C2, "FEE_PAID", "50.00")), m);
        assertThat(rows.get(0).key()).isEqualTo(B2);
    }
    @Test void theServiceUsesTheCompanysClientsAndStaysAdminOnly() throws Exception {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/application/internal/InsBrokIncomeService.java"));
        assertThat(s).contains("incomeRollupByBranch(facts, clientBranches(tenantId))");
        assertThat(s).contains("FROM insbrok_clients WHERE tenant_id = ? AND branch_label_id IS NOT NULL");
        assertThat(s).contains("\"insbrok_client_labels\", \"name\"");
        assertThat(s.indexOf("requireSeesEverything(") < s.indexOf("incomeRollupByBranch(")).isTrue();
    }
}
