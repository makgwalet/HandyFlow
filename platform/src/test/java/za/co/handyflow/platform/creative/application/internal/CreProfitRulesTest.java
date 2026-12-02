package za.co.handyflow.platform.creative.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class CreProfitRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static CreProfitRules.JobFacts job(UUID customer, String client, String type, String revenue, String timeCost, String otherCost) {
        return new CreProfitRules.JobFacts(UUID.randomUUID(), "Job " + client, customer, client, type, revenue == null ? null : d(revenue),
                d("10"), d("0"), d(timeCost), d(otherCost));
    }

    @Test @DisplayName("group by client joins jobs of one customer id even if the typed name differs, and unlinked jobs by name ignoring case")
    void byClient() {
        UUID c = UUID.randomUUID();
        var rows = CreProfitRules.group(List.of(
                job(c, "Acme", "LOGO", "1000", "300", "100"),
                job(c, "ACME Ltd", "WEB", "500", "100", "0"),
                job(null, "Bob", "LOGO", "200", "50", "0"),
                job(null, " bob ", "LOGO", "300", "50", "0")), CreProfitRules.GroupBy.CLIENT);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).label()).isEqualTo("Acme");
        assertThat(rows.get(0).jobs()).isEqualTo(2);
        assertThat(rows.get(0).revenue()).isEqualByComparingTo("1500");
        assertThat(rows.get(0).cost()).isEqualByComparingTo("500");
        assertThat(rows.get(0).margin()).isEqualByComparingTo("1000");
        assertThat(rows.get(0).marginPercent()).isEqualByComparingTo("66.7");
        assertThat(rows.get(1).jobs()).isEqualTo(2);
    }

    @Test @DisplayName("group by type and by job")
    void byTypeAndJob() {
        var jobs = List.of(job(null, "A", "LOGO", "100", "10", "0"), job(null, "B", "LOGO", "100", "10", "0"), job(null, "C", "WEB", "50", "5", "0"));
        assertThat(CreProfitRules.group(jobs, CreProfitRules.GroupBy.TYPE)).extracting("label").containsExactly("LOGO", "WEB");
        assertThat(CreProfitRules.group(jobs, CreProfitRules.GroupBy.JOB)).hasSize(3);
    }

    @Test @DisplayName("a job with no revenue counts as cost, is flagged, and a loss shows as negative margin with no percent")
    void noRevenue() {
        var rows = CreProfitRules.group(List.of(job(null, "A", "LOGO", null, "200", "50")), CreProfitRules.GroupBy.CLIENT);
        var r = rows.get(0);
        assertThat(r.jobsWithoutRevenue()).isEqualTo(1);
        assertThat(r.revenue()).isEqualByComparingTo("0");
        assertThat(r.margin()).isEqualByComparingTo("-250");
        assertThat(r.marginPercent()).isNull();
        assertThat(r.lossMaking()).isTrue();
    }

    @Test @DisplayName("break-even is not loss making")
    void breakEven() {
        var r = CreProfitRules.total(List.of(job(null, "A", "LOGO", "100", "100", "0")));
        assertThat(r.margin()).isEqualByComparingTo("0");
        assertThat(r.lossMaking()).isFalse();
        assertThat(r.marginPercent()).isEqualByComparingTo("0.0");
    }

    @Test @DisplayName("total sums everything; an empty list gives zeros")
    void total() {
        var t = CreProfitRules.total(List.of(job(null, "A", "X", "100", "20", "5"), job(null, "B", "X", "300", "40", "5")));
        assertThat(t.jobs()).isEqualTo(2);
        assertThat(t.revenue()).isEqualByComparingTo("400");
        assertThat(t.cost()).isEqualByComparingTo("70");
        assertThat(t.hours()).isEqualByComparingTo("20");
        var empty = CreProfitRules.total(List.of());
        assertThat(empty.jobs()).isZero();
        assertThat(empty.revenue()).isEqualByComparingTo("0");
        assertThat(empty.marginPercent()).isNull();
    }

    @Test @DisplayName("rows are ordered by revenue, largest first")
    void order() {
        var rows = CreProfitRules.group(List.of(job(null, "Small", "A", "10", "0", "0"), job(null, "Big", "A", "999", "0", "0")), CreProfitRules.GroupBy.CLIENT);
        assertThat(rows).extracting("label").containsExactly("Big", "Small");
    }

    @Test @DisplayName("group names parse in any case, default to client, and bad ones are null")
    void parse() {
        assertThat(CreProfitRules.parse(null)).isEqualTo(CreProfitRules.GroupBy.CLIENT);
        assertThat(CreProfitRules.parse("type")).isEqualTo(CreProfitRules.GroupBy.TYPE);
        assertThat(CreProfitRules.parse(" JOB ")).isEqualTo(CreProfitRules.GroupBy.JOB);
        assertThat(CreProfitRules.parse("nonsense")).isNull();
    }
}
