package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.IncomeFact;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.PolicyFact;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.Split;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Adviser splits (0924): the rules for a valid split, sharing an amount to the cent, and what the by-adviser view sees. */
class InsBrokSplitTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final UUID A = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa"), B = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb"),
            C = UUID.fromString("cccccccc-cccc-cccc-cccc-cccccccccccc"), CLIENT = UUID.fromString("c1c1c1c1-0000-0000-0000-000000000001"),
            P1 = UUID.fromString("91919191-0000-0000-0000-000000000001"), P2 = UUID.fromString("92929292-0000-0000-0000-000000000002");

    // ── what can be saved ──

    @Test void noSplitIsNotAProblem() {
        assertThat(InsBrokRules.splitProblem(null) == null && InsBrokRules.splitProblem(List.of()) == null).isTrue();
    }
    @Test void aGoodSplitPasses() {
        assertThat(InsBrokRules.splitProblem(List.of(new Split(B, 60), new Split(C, 40))) == null).isTrue();
        assertThat(InsBrokRules.splitProblem(List.of(new Split(A, 20), new Split(B, 20), new Split(C, 20), new Split(UUID.randomUUID(), 20), new Split(UUID.randomUUID(), 20))) == null).isTrue();
    }
    @Test void oneAdviserIsNotASplit() {
        assertThat(InsBrokRules.splitProblem(List.of(new Split(B, 100)))).contains("at least two");
    }
    @Test void moreThanFiveAdvisersIsRefused() {
        List<Split> six = List.of(new Split(UUID.randomUUID(), 20), new Split(UUID.randomUUID(), 20), new Split(UUID.randomUUID(), 20),
                new Split(UUID.randomUUID(), 20), new Split(UUID.randomUUID(), 10), new Split(UUID.randomUUID(), 10));
        assertThat(InsBrokRules.splitProblem(six)).contains("at most 5");
    }
    @Test void sharesMustAddUpToOneHundred() {
        assertThat(InsBrokRules.splitProblem(List.of(new Split(B, 60), new Split(C, 30)))).contains("add up to 100").contains("90");
        assertThat(InsBrokRules.splitProblem(List.of(new Split(B, 60), new Split(C, 50)))).contains("110");
    }
    @Test void anAdviserCanAppearOnlyOnce() {
        assertThat(InsBrokRules.splitProblem(List.of(new Split(B, 50), new Split(B, 50)))).contains("only once");
    }
    @Test void everyShareIsAWholePercentFromOneToOneHundred() {
        assertThat(InsBrokRules.splitProblem(List.of(new Split(B, 100), new Split(C, 0)))).contains("1 to 100");
        assertThat(InsBrokRules.splitProblem(List.of(new Split(B, 120), new Split(C, -20)))).contains("1 to 100");
    }
    @Test void everyLineNeedsAnAdviser() {
        assertThat(InsBrokRules.splitProblem(List.of(new Split(null, 50), new Split(C, 50)))).contains("Choose an adviser");
    }

    // ── sharing an amount ──

    @Test void anEvenAmountSharesCleanly() {
        var out = InsBrokRules.apportion(d("200.00"), List.of(new Split(B, 60), new Split(C, 40)));
        assertThat(out.get(0).getValue().compareTo(d("120.00")) == 0 && out.get(1).getValue().compareTo(d("80.00")) == 0).isTrue();
    }
    @Test void theSharesAlwaysAddUpToTheAmountAndTheRemainderGoesToTheFirstAdviser() {
        // 100.01 at 50/50: each 50.005 rounds half up to 50.01, which is 0.01 too much, so the first adviser gives it back.
        var out = InsBrokRules.apportion(d("100.01"), List.of(new Split(B, 50), new Split(C, 50)));
        assertThat(out.get(0).getValue().compareTo(d("50.00")) == 0 && out.get(1).getValue().compareTo(d("50.01")) == 0).isTrue();
        assertThat(out.get(0).getValue().add(out.get(1).getValue()).compareTo(d("100.01")) == 0).isTrue();
        var three = InsBrokRules.apportion(d("100.00"), List.of(new Split(A, 33), new Split(B, 33), new Split(C, 34)));
        assertThat(three.stream().map(java.util.Map.Entry::getValue).reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(d("100.00")) == 0).isTrue();
    }
    @Test void aNegativeAmountSharesTheSameWayAndStillAddsUp() {
        var out = InsBrokRules.apportion(d("-100.01"), List.of(new Split(B, 50), new Split(C, 50)));
        assertThat(out.get(0).getValue().add(out.get(1).getValue()).compareTo(d("-100.01")) == 0).isTrue();
        assertThat(out.get(1).getValue().compareTo(d("-50.01")) == 0).isTrue();
    }
    @Test void aHalfCentRoundsAwayFromZeroForAShare() {
        // 0.01 at 50/50: each share 0.005 rounds half up to 0.01, so 0.02 is given and 0.01 is taken back from the first.
        var out = InsBrokRules.apportion(d("0.01"), List.of(new Split(B, 50), new Split(C, 50)));
        assertThat(out.get(0).getValue().compareTo(d("0.00")) == 0 && out.get(1).getValue().compareTo(d("0.01")) == 0).isTrue();
    }

    // ── what the by-adviser view sees ──

    private static PolicyFact fact(UUID policy, String kind, String amount) {
        return new PolicyFact(new IncomeFact(CLIENT, null, A, kind, d(amount)), policy);
    }

    @Test void aSplitPolicyIsSharedAndAnUnsplitOneStaysWithTheClientsAdviser() {
        var facts = List.of(fact(P1, "EXPECTED", "100.01"), fact(P2, "EXPECTED", "50.00"));
        var out = InsBrokRules.adviserFacts(facts, Map.of(P1, List.of(new Split(B, 50), new Split(C, 50))));
        assertThat(out).hasSize(3);
        assertThat(out.stream().filter(f -> B.equals(f.adviserId())).findFirst().get().amount().compareTo(d("50.00")) == 0).isTrue();
        assertThat(out.stream().filter(f -> C.equals(f.adviserId())).findFirst().get().amount().compareTo(d("50.01")) == 0).isTrue();
        assertThat(out.stream().filter(f -> A.equals(f.adviserId())).findFirst().get().amount().compareTo(d("50.00")) == 0).isTrue();
    }
    @Test void theGrandTotalDoesNotChange() {
        var facts = List.of(fact(P1, "INSURER_COMMISSION", "333.33"), fact(P1, "CLAWBACK", "-10.01"), fact(P2, "EXPECTED", "50.00"));
        var out = InsBrokRules.adviserFacts(facts, Map.of(P1, List.of(new Split(A, 33), new Split(B, 33), new Split(C, 34))));
        BigDecimal before = facts.stream().map(f -> f.fact().amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal after = out.stream().map(IncomeFact::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(after.compareTo(before) == 0).isTrue();
    }
    @Test void aFactWithNoPolicyIsLeftAlone() {
        var f = new PolicyFact(new IncomeFact(null, null, null, "INSURER_UNMATCHED", d("10.00")), null);
        var out = InsBrokRules.adviserFacts(List.of(f), Map.of(P1, List.of(new Split(B, 50), new Split(C, 50))));
        assertThat(out).hasSize(1);
        assertThat(out.get(0).adviserId() == null).isTrue();
    }
    @Test void everyKindOfFactIsSharedNotJustOne() {
        var facts = List.of(fact(P1, "CLIENT_COMMISSION_PAID", "10.00"), fact(P1, "FEE_PAID", "10.00"), fact(P1, "CLAWBACK", "-4.00"));
        var out = InsBrokRules.adviserFacts(facts, Map.of(P1, List.of(new Split(B, 50), new Split(C, 50))));
        assertThat(out).hasSize(6);
        assertThat(out.stream().anyMatch(f -> A.equals(f.adviserId()))).isFalse();
    }
    @Test void theRollupByAdviserCreditsEachAdviserTheirShare() {
        var facts = List.of(fact(P1, "INSURER_COMMISSION", "200.00"));
        var rows = InsBrokRules.incomeRollup(InsBrokRules.adviserFacts(facts, Map.of(P1, List.of(new Split(B, 70), new Split(C, 30)))), "ADVISER");
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).key()).isEqualTo(B);
        assertThat(rows.get(0).totals().get("INSURER_COMMISSION").compareTo(d("140.00")) == 0).isTrue();
        assertThat(rows.get(1).totals().get("INSURER_COMMISSION").compareTo(d("60.00")) == 0).isTrue();
    }

    // ── wiring ──

    private static String src(String rel) throws IOException { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/" + rel)); }

    @Test void onlyAdminsCanChangeASplitAndAReadIsNotCached() throws IOException {
        String c = src("api/InsBrokPolicySplitController.java");
        int put = c.indexOf("@PutMapping");
        assertThat(c.substring(put, c.indexOf("public", put))).contains("hasAuthority('INSURANCEBROKERAGE_ADMIN')").doesNotContain("MANAGE");
        int get = c.indexOf("@GetMapping");
        assertThat(c.substring(get, c.indexOf("@PutMapping"))).contains("no-store");
    }
    @Test void everySplitQueryIsLimitedToTheCompany() throws IOException {
        String s = src("application/internal/InsBrokPolicySplitService.java");
        for (String q : List.of("FROM insbrok_policy_splits s", "DELETE FROM insbrok_policy_splits WHERE tenant_id = ? AND policy_id = ?", "FROM insbrok_policy_splits WHERE tenant_id = ? AND policy_id = ?\"", "FROM insbrok_policies WHERE tenant_id = ? AND id = ?", "FROM insbrok_policy_splits WHERE tenant_id = ? ORDER"))
            assertThat(s).as(q).contains(q);
        assertThat(s).contains("access.requireClient(tenantId, clients.get(0))").contains("count(*) FROM users WHERE id = ? AND tenant_id = ?");
    }
    @Test void theChangeIsRecordedWithoutAnyNamesOrIds() throws IOException {
        String s = src("application/internal/InsBrokPolicySplitService.java");
        int at = s.indexOf("history.record");
        String rec = s.substring(at, s.indexOf(");", at));
        assertThat(rec).contains("SPLIT_CHANGED").doesNotContain("getName").doesNotContain("adviserUserId").doesNotContain("Name");
        // only the count and the percents may go in the message: the list itself is used exactly three times (empty check, percents, size)
        assertThat(rec.split("wanted", -1).length - 1).isEqualTo(3);
        assertThat(rec).contains("s.percent()");
    }
    @Test void theIncomeReportUsesTheSplitsAndARenewalKeepsThem() throws IOException {
        assertThat(src("application/internal/InsBrokIncomeService.java")).contains("InsBrokRules.adviserFactsDated(policyFacts, splits.allByPolicy(tenantId), LocalDate.now())");
        assertThat(src("application/internal/InsBrokPolicyService.java")).contains("splits.copy(tenantId, current.getId(), renewal.getId())");
    }
    @Test void aSplitPostsNothing() throws IOException {
        String s = src("application/internal/InsBrokPolicySplitService.java");
        assertThat(s).doesNotContain("AccountingFacade").doesNotContain("postOnce");
    }
}
