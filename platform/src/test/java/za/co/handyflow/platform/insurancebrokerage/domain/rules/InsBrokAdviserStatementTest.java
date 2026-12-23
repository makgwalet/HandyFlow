package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.IncomeFact;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.PolicyFact;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.Split;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.StatementLine;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Adviser statement (0925): the month, who is credited with what, and who may open it. */
class InsBrokAdviserStatementTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final UUID A = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"), B = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"),
            C = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc"), P1 = UUID.fromString("91919191-0000-0000-0000-000000000001"), P2 = UUID.fromString("92929292-0000-0000-0000-000000000002");

    private static PolicyFact fact(UUID policy, UUID adviser, String kind, String amount) { return new PolicyFact(new IncomeFact(null, null, adviser, kind, d(amount)), policy); }
    private static BigDecimal amount(StatementLine l, String kind) { return l.amounts().get(kind); }

    // ── the month ──

    @Test void aMonthLooksLikeYearDashMonth() {
        assertThat(InsBrokRules.monthProblem("2026-12") == null && InsBrokRules.monthProblem("2000-01") == null && InsBrokRules.monthProblem("2100-12") == null).isTrue();
        for (String bad : new String[]{null, "", "2026-13", "2026-00", "2026-1", "26-12", "2026-12-01", "abcd-ef", "1999-12", "2101-01"})
            assertThat(InsBrokRules.monthProblem(bad)).as(String.valueOf(bad)).isNotNull();
    }
    @Test void aMonthRunsFromTheFirstToTheLastDay() {
        assertThat(InsBrokRules.monthStart("2026-12")).isEqualTo(LocalDate.of(2026, 12, 1));
        assertThat(InsBrokRules.monthEnd("2026-12")).isEqualTo(LocalDate.of(2026, 12, 31));
        assertThat(InsBrokRules.monthEnd("2026-02")).isEqualTo(LocalDate.of(2026, 2, 28));
        assertThat(InsBrokRules.monthEnd("2028-02")).isEqualTo(LocalDate.of(2028, 2, 29));
        assertThat(InsBrokRules.monthEnd("2026-04")).isEqualTo(LocalDate.of(2026, 4, 30));
    }
    @Test void aBadMonthIsRefusedNotGuessed() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> InsBrokRules.requireMonth("2026-13"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> InsBrokRules.monthStart("nope"));
    }

    // ── the lines ──

    @Test void anAdviserSeesOnlyTheirOwnShareOfASplitPolicy() {
        var shares = InsBrokRules.adviserShares(List.of(fact(P1, A, "INSURER_COMMISSION", "200.00")), Map.of(P1, List.of(new Split(B, 70), new Split(C, 30))));
        var forB = InsBrokRules.statementLines(shares, B);
        var forC = InsBrokRules.statementLines(shares, C);
        assertThat(forB).hasSize(1);
        assertThat(amount(forB.get(0), "INSURER_COMMISSION").compareTo(d("140.00")) == 0).isTrue();
        assertThat(amount(forC.get(0), "INSURER_COMMISSION").compareTo(d("60.00")) == 0).isTrue();
        assertThat(InsBrokRules.statementLines(shares, A)).isEmpty();
    }
    @Test void anUnsplitPolicyGoesToTheClientsAdviser() {
        var shares = InsBrokRules.adviserShares(List.of(fact(P2, A, "CLIENT_COMMISSION_PAID", "50.00")), Map.of(P1, List.of(new Split(B, 50), new Split(C, 50))));
        assertThat(amount(InsBrokRules.statementLines(shares, A).get(0), "CLIENT_COMMISSION_PAID").compareTo(d("50.00")) == 0).isTrue();
        assertThat(InsBrokRules.statementLines(shares, B)).isEmpty();
    }
    @Test void onlyTheStatementKindsAreListed() {
        var shares = List.of(fact(P1, A, "EXPECTED", "999.00"), fact(P1, A, "FEE_CHARGED", "5.00"), fact(P1, A, "FEE_WAIVED", "6.00"), fact(P1, A, "INSURER_UNMATCHED", "7.00"),
                fact(P1, A, "EXPECTED_RECEIVED", "8.00"), fact(P1, A, "FEE_PAID", "10.00"));
        var lines = InsBrokRules.statementLines(shares, A);
        assertThat(lines).hasSize(1);
        assertThat(InsBrokRules.statementTotals(lines).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(d("10.00")) == 0).isTrue();
        assertThat(InsBrokRules.STATEMENT_KINDS).containsExactly("INSURER_COMMISSION", "CLIENT_COMMISSION_PAID", "FEE_PAID", "CLAWBACK");
    }
    @Test void clawbacksAreShownBesideCommissionNotTakenOffIt() {
        var lines = InsBrokRules.statementLines(List.of(fact(P1, A, "INSURER_COMMISSION", "100.00"), fact(P1, A, "CLAWBACK", "30.00")), A);
        assertThat(lines).hasSize(1);
        assertThat(amount(lines.get(0), "INSURER_COMMISSION").compareTo(d("100.00")) == 0 && amount(lines.get(0), "CLAWBACK").compareTo(d("30.00")) == 0).isTrue();
    }
    @Test void oneLinePerPolicyWithEveryKindPresent() {
        var lines = InsBrokRules.statementLines(List.of(fact(P1, A, "INSURER_COMMISSION", "10.00"), fact(P1, A, "INSURER_COMMISSION", "5.00"), fact(P2, A, "FEE_PAID", "2.00")), A);
        assertThat(lines).hasSize(2);
        assertThat(amount(lines.get(0), "INSURER_COMMISSION").compareTo(d("15.00")) == 0).isTrue();
        assertThat(List.copyOf(lines.get(0).amounts().keySet()).equals(InsBrokRules.STATEMENT_KINDS)).isTrue();
        assertThat(amount(lines.get(1), "CLAWBACK").compareTo(BigDecimal.ZERO) == 0).isTrue();
    }
    @Test void incomeNotTiedToAPolicyGetsItsOwnLine() {
        var lines = InsBrokRules.statementLines(List.of(fact(null, A, "FEE_PAID", "20.00"), fact(P1, A, "FEE_PAID", "1.00")), A);
        assertThat(lines).hasSize(2);
        assertThat(lines.stream().anyMatch(l -> l.policyId() == null)).isTrue();
    }
    @Test void noAdviserMeansNoLines() {
        assertThat(InsBrokRules.statementLines(List.of(fact(P1, A, "FEE_PAID", "1.00")), null)).isEmpty();
    }
    @Test void everyAdvisersStatementsAddUpToTheReport() {
        var facts = List.of(fact(P1, A, "INSURER_COMMISSION", "333.33"), fact(P1, A, "CLAWBACK", "10.01"), fact(P2, A, "CLIENT_COMMISSION_PAID", "50.00"));
        var shares = InsBrokRules.adviserShares(facts, Map.of(P1, List.of(new Split(A, 33), new Split(B, 33), new Split(C, 34))));
        BigDecimal sum = BigDecimal.ZERO;
        for (UUID who : List.of(A, B, C)) sum = sum.add(InsBrokRules.statementTotals(InsBrokRules.statementLines(shares, who)).values().stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        assertThat(sum.compareTo(d("393.34")) == 0).isTrue();
    }

    // ── wiring ──

    private static String src(String rel) throws IOException { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/" + rel)); }

    @Test void anyoneWithModuleAccessMayAskButOnlyForThemselvesUnlessTheySeeEverything() throws IOException {
        String s = src("application/internal/InsBrokAdviserStatementService.java");
        assertThat(s).contains("boolean seesAll = InsBrokAccessService.seesEverything();")
                .contains("if (!seesAll && !adviser.equals(me)) throw new AccessDeniedException(");
        assertThat(s.indexOf("throw new AccessDeniedException(") < s.indexOf("income.factsInRange(")).isTrue();
        String c = src("api/InsBrokAdviserStatementController.java");
        assertThat(c).contains("INSURANCEBROKERAGE_READ").contains("INSURANCEBROKERAGE_VIEW_ALL").contains("no-store");
    }
    @Test void aPersonWhoDoesNotSeeEveryClientNeverGetsAClientName() throws IOException {
        String s = src("application/internal/InsBrokAdviserStatementService.java");
        assertThat(s).contains("if (seesAll) m.put(\"client\", p.get(\"client\"));").contains("if (withClient) m.put(\"client\", rs.getString(\"client_name\"));");
    }
    @Test void everyQueryIsForThisCompanyAndTheAdviserMustBeAUserOfIt() throws IOException {
        String s = src("application/internal/InsBrokAdviserStatementService.java");
        assertThat(s).contains("FROM users WHERE id = ? AND tenant_id = ?").contains("WHERE p.tenant_id = ? AND p.id IN (")
                .contains("i.tenant_id = p.tenant_id").contains("c.tenant_id = p.tenant_id");
    }
    @Test void theStatementReadsAndPostsNothing() throws IOException {
        String s = src("application/internal/InsBrokAdviserStatementService.java");
        for (String w : new String[]{"jdbc.update(", "INSERT ", "UPDATE ", "DELETE ", "history.record(", "AccountingFacade", "postOnce"}) assertThat(s).as(w).doesNotContain(w);
        assertThat(s).contains("@Transactional(readOnly = true)");
    }
    @Test void theStatementUsesTheSplitsAndTheSameFactsAsTheReport() throws IOException {
        String s = src("application/internal/InsBrokAdviserStatementService.java");
        assertThat(s).contains("InsBrokRules.adviserSharesDated(income.factsInRange(tenantId, from, to), splits.allByPolicy(tenantId), java.time.LocalDate.now())");
        assertThat(src("application/internal/InsBrokIncomeService.java")).contains("List<InsBrokRules.PolicyFact> factsInRange(TenantId tenantId, LocalDate from, LocalDate to) { return facts(tenantId, from, to); }");
    }
}
