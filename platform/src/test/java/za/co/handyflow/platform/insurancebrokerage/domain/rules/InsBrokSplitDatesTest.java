package za.co.handyflow.platform.insurancebrokerage.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.IncomeFact;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.PolicyFact;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.Split;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.SplitVersion;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class InsBrokSplitDatesTest {
    private static final UUID P1 = UUID.randomUUID(), CLIENT = UUID.randomUUID(), A = UUID.randomUUID(), B = UUID.randomUUID(), C = UUID.randomUUID();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);

    private static LocalDate d(String s) { return LocalDate.parse(s); }
    private static PolicyFact fact(String date, String amount) { return new PolicyFact(new IncomeFact(CLIENT, null, A, "INSURER_COMMISSION", new BigDecimal(amount)), P1, date == null ? null : d(date)); }
    private static final List<SplitVersion> TWO = List.of(
            new SplitVersion(d("2000-01-01"), List.of(new Split(A, 60), new Split(B, 40))),
            new SplitVersion(d("2026-07-01"), List.of(new Split(A, 50), new Split(C, 50))));

    private static String who(List<PolicyFact> out, UUID adviser) {
        return out.stream().filter(p -> adviser.equals(p.fact().adviserId())).map(p -> p.fact().amount().toPlainString()).findFirst().orElse("none");
    }

    @Test void eachLineUsesTheSplitInForceOnItsOwnDate() {
        var out = InsBrokRules.adviserSharesDated(List.of(fact("2026-06-30", "100.00"), fact("2026-07-01", "100.00")), Map.of(P1, TWO), TODAY);
        assertThat(out.size()).isEqualTo(4);
        assertThat(out.get(0).fact().adviserId().equals(A) && out.get(0).fact().amount().compareTo(new BigDecimal("60")) == 0).isTrue();
        assertThat(out.get(1).fact().adviserId().equals(B) && out.get(1).fact().amount().compareTo(new BigDecimal("40")) == 0).isTrue();
        assertThat(out.get(2).fact().adviserId().equals(A) && out.get(2).fact().amount().compareTo(new BigDecimal("50")) == 0).isTrue();
        assertThat(out.get(3).fact().adviserId().equals(C)).isTrue();
    }

    @Test void theSharedLinesKeepTheirDate() {
        var out = InsBrokRules.adviserSharesDated(List.of(fact("2026-06-30", "100.00")), Map.of(P1, TWO), TODAY);
        assertThat(out.get(0).date().equals(d("2026-06-30")) && out.get(1).date().equals(d("2026-06-30"))).isTrue();
    }

    @Test void aLaterChangeDoesNotRestateEarlierMonths() {
        var before = InsBrokRules.adviserSharesDated(List.of(fact("2026-03-15", "100.00")), Map.of(P1, List.of(TWO.get(0))), TODAY);
        var after = InsBrokRules.adviserSharesDated(List.of(fact("2026-03-15", "100.00")), Map.of(P1, TWO), TODAY);
        assertThat(before.size()).isEqualTo(after.size());
        assertThat(who(before, A).equals(who(after, A)) && who(before, B).equals(who(after, B))).isTrue();
    }

    @Test void beforeTheFirstVersionTheClientsAdviserIsCredited() {
        var out = InsBrokRules.adviserSharesDated(List.of(fact("2026-01-01", "100.00")), Map.of(P1, List.of(new SplitVersion(d("2026-07-01"), List.of(new Split(B, 50), new Split(C, 50))))), TODAY);
        assertThat(out.size()).isEqualTo(1);
        assertThat(out.get(0).fact().adviserId().equals(A)).isTrue();
    }

    @Test void anEmptyVersionMeansNotSplitFromThatDate() {
        var vs = List.of(TWO.get(0), new SplitVersion(d("2026-09-01"), List.of()));
        var out = InsBrokRules.adviserSharesDated(List.of(fact("2026-08-31", "100.00"), fact("2026-09-01", "100.00")), Map.of(P1, vs), TODAY);
        assertThat(out.size()).isEqualTo(3);
        assertThat(out.get(2).fact().adviserId().equals(A) && out.get(2).fact().amount().compareTo(new BigDecimal("100")) == 0).isTrue();
    }

    @Test void aLineWithNoDateUsesTodaysSplitAndVersionOrderDoesNotMatter() {
        var shuffled = List.of(TWO.get(1), TWO.get(0));
        var out = InsBrokRules.adviserSharesDated(List.of(fact(null, "100.00")), Map.of(P1, shuffled), TODAY);
        assertThat(out.get(1).fact().adviserId().equals(C)).isTrue();
        var future = InsBrokRules.adviserSharesDated(List.of(fact(null, "100.00")), Map.of(P1, List.of(TWO.get(0), new SplitVersion(d("2027-01-01"), List.of(new Split(B, 50), new Split(C, 50))))), TODAY);
        assertThat(future.get(1).fact().adviserId().equals(B)).isTrue();
    }

    @Test void theTotalNeverChanges() {
        var facts = List.of(fact("2026-06-30", "100.01"), fact("2026-07-02", "-33.33"), fact("2026-12-01", "0.05"));
        var out = InsBrokRules.adviserSharesDated(facts, Map.of(P1, TWO), TODAY);
        BigDecimal in = facts.stream().map(p -> p.fact().amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal sum = out.stream().map(p -> p.fact().amount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(in.compareTo(sum) == 0).isTrue();
    }

    @Test void theOldUndatedFormStillWorks() {
        var out = InsBrokRules.adviserShares(List.of(fact("2020-01-01", "100.00")), Map.of(P1, List.of(new Split(A, 70), new Split(B, 30))));
        assertThat(out.size()).isEqualTo(2);
    }

    @Test void theStartDateMustBeBetween2000And2100() {
        assertThat(InsBrokRules.splitDateProblem(d("2000-01-01"))).isNull();
        assertThat(InsBrokRules.splitDateProblem(d("2100-12-31"))).isNull();
        assertThat(InsBrokRules.splitDateProblem(d("1999-12-31")) != null).isTrue();
        assertThat(InsBrokRules.splitDateProblem(d("2101-01-01")) != null).isTrue();
        assertThat(InsBrokRules.splitDateProblem(null) != null).isTrue();
    }

    // ── wiring ──
    private static String src(String rel) throws IOException { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/insurancebrokerage/" + rel)); }

    @Test void everyIncomeLineCarriesItsOwnDate() throws IOException {
        String s = src("application/internal/InsBrokIncomeService.java");
        assertThat(s.split("GROUP BY 1, 2, 3, 4, 7", -1).length - 1).isEqualTo(6);
        assertThat(s.contains("s.statement_date AS fact_date")).isTrue();
        assertThat(s.contains("CAST(pay.recorded_at AS date) FROM")).isTrue();
        assertThat(s.contains("CAST(cb.created_at AS date) FROM")).isTrue();
        assertThat(s.contains("rs.getObject(\"fact_date\", LocalDate.class)")).isTrue();
        assertThat(s.contains("feeSelect(\"FEE_PAID\", \"fe.status = 'PAID' AND fe.paid_on BETWEEN ? AND ?\", \"fe.paid_on\")")).isTrue();
        assertThat(s.contains("feeSelect(\"FEE_CHARGED\", \"fe.charged_on BETWEEN ? AND ?\", \"fe.charged_on\")")).isTrue();
    }

    @Test void changingASplitNeedsAnAdminRecordsOnlyPercentsCountAndDateAndTouchesOnlyThatDate() throws IOException {
        String c = src("api/InsBrokPolicySplitController.java");
        for (String m : new String[]{"@PutMapping", "@DeleteMapping"})
            assertThat(c.substring(c.indexOf(m), c.indexOf("public", c.indexOf(m))).contains("hasAuthority('INSURANCEBROKERAGE_ADMIN')")).isTrue();
        String s = src("application/internal/InsBrokPolicySplitService.java");
        assertThat(s.split("DELETE FROM insbrok_policy_splits WHERE tenant_id = \\? AND policy_id = \\? AND effective_from = \\?", -1).length - 1).isEqualTo(2);
        assertThat(s.contains("if (n == 0) throw new ResourceNotFoundException(\"InsBrokPolicySplit\"")).isTrue();
        assertThat(s.split("DELETE FROM insbrok_policy_splits", -1).length - 1).isEqualTo(2);
        assertThat(s.contains("InsBrokRules.splitDateProblem(from)")).isTrue();
        assertThat(c.contains("req.effectiveFrom() == null ? java.time.LocalDate.now() : req.effectiveFrom()")).isTrue();
        assertThat(s.contains("+ \" from \" + from)")).isTrue();
        assertThat(s.contains("\"Adviser split starting \" + from + \" removed\"")).isTrue();
    }

    @Test void aRenewalKeepsEveryVersion() throws IOException {
        String s = src("application/internal/InsBrokPolicySplitService.java");
        assertThat(s.contains("SELECT gen_random_uuid(), tenant_id, ?, adviser_user_id, percent, effective_from, created_by FROM insbrok_policy_splits WHERE tenant_id = ? AND policy_id = ?")).isTrue();
    }

    @Test void theStatementUsesTheSameDatedSplits() throws IOException {
        assertThat(src("application/internal/InsBrokAdviserStatementService.java").contains("adviserSharesDated(")).isTrue();
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1477__insbrok_policy_split_dates.sql"));
        assertThat(m.contains("effective_from DATE NOT NULL DEFAULT DATE '2000-01-01'")).isTrue();
        assertThat(m.contains("DROP CONSTRAINT IF EXISTS insbrok_policy_splits_tenant_id_policy_id_adviser_user_id_key")).isTrue();
        assertThat(m.contains("(tenant_id, policy_id, effective_from, adviser_user_id)")).isTrue();
    }
}
