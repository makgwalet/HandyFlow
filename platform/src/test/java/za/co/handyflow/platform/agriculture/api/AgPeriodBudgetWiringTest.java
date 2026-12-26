package za.co.handyflow.platform.agriculture.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** Date-range (livestock) budgets, V1516. Reads source, so it needs no Spring context. */
class AgPeriodBudgetWiringTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/agriculture");
    private static final Path MIGRATION = Path.of("src/main/resources/db/migration/V1516__agriculture_period_budgets.sql");

    private static String code(String rel) throws IOException {
        return Files.readString(ROOT.resolve(rel)).replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("(?m)//.*$", "");
    }

    @Test
    @DisplayName("V1516 adds no permission and grants nothing; every old budget stays a season budget; the kind and its dates are tied together by a CHECK")
    void migration() throws IOException {
        String sql = Files.readString(MIGRATION).replaceAll("(?m)--.*$", "");
        assertFalse(sql.contains("INSERT INTO"));
        assertFalse(sql.contains("role_permissions"));
        assertTrue(sql.contains("kind         VARCHAR(10) NOT NULL DEFAULT 'SEASON'"));
        assertTrue(sql.contains("ALTER COLUMN season_id DROP NOT NULL"));
        assertTrue(sql.contains("kind = 'SEASON' AND season_id IS NOT NULL AND period_start IS NULL AND period_end IS NULL"));
        assertTrue(sql.contains("kind = 'PERIOD' AND season_id IS NULL AND period_start IS NOT NULL AND period_end IS NOT NULL AND period_end >= period_start"));
        assertTrue(sql.contains("ON ag_budgets (tenant_id, farm_id, period_start, period_end) WHERE kind = 'PERIOD' AND status = 'DRAFT'"));
        assertTrue(sql.contains("ON ag_budgets (tenant_id, farm_id, period_start, period_end) WHERE kind = 'PERIOD' AND status = 'APPROVED'"));
    }

    @Test
    @DisplayName("every dated query names the tenant and the farm's own animals and groups, and bounds the dates on both sides")
    void datedQueries() throws IOException {
        for (String f : new String[] {"domain/repository/AgFeedRecordRepository.java", "domain/repository/AgHealthEventRepository.java"}) {
            String s = code(f);
            Matcher m = Pattern.compile("@Query\\(\"(SELECT [a-z]\\.animalId, [a-z]\\.groupId.*?)\"\\)\\s*List<Object\\[\\]> sumCostBetweenForFarm", Pattern.DOTALL).matcher(s);
            assertTrue(m.find(), f);
            String q = m.group(1).replace("\"\n            + \"", "");
            assertTrue(q.contains(":from") && q.contains(":to"), f);
            assertTrue(q.contains(">= :from") && q.contains("<= :to"), f);
            assertTrue(q.contains("tenantId = :tenantId"), f);
            assertEquals(3, countOf(q, "tenantId = :tenantId"), f);          // the record itself, and the animals and groups it may belong to
            assertTrue(q.contains("a.farmId = :farmId") && q.contains("g.farmId = :farmId"), f);
        }
        String c = code("domain/repository/AgCostEntryRepository.java");
        assertTrue(c.contains("e.entryDate >= :from AND e.entryDate <= :to GROUP BY e.targetType, e.targetId, e.category"));
        assertTrue(c.contains("e.tenantId = :tenantId AND e.farmId = :farmId \"\n            + \"AND e.entryDate"));
        String sales = code("domain/repository/AgSalesAllocationRepository.java");
        assertTrue(sales.contains("a.tenantId = :tenantId AND a.farmId = :farmId AND a.status = 'ACTIVE' AND a.soldOn >= :from AND a.soldOn <= :to"));
    }

    @Test
    @DisplayName("the lookups of a date-range budget match the farm, both dates and the status, and the tenant")
    void periodLookups() throws IOException {
        String s = code("domain/repository/AgBudgetRepository.java").replace("\"\n            + \"", "");
        assertTrue(s.contains("b.tenantId = :tenantId AND b.farmId = :farmId AND b.kind = 'PERIOD' AND b.periodStart = :start AND b.periodEnd = :end AND b.status = :status"));
        assertTrue(s.contains("b.tenantId = :tenantId AND b.farmId = :farmId AND b.kind = 'PERIOD' AND b.periodStart = :start AND b.periodEnd = :end\")"));
    }

    private static int countOf(String s, String what) {
        int n = 0, i = 0;
        while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); }
        return n;
    }

    @Test
    @DisplayName("a period budget reads dated actuals, a season budget reads the season's Profitability report, and neither is stored")
    void service() throws IOException {
        String s = code("application/internal/AgBudgetService.java");
        assertTrue(s.contains("if (b.isPeriod())"));
        assertTrue(s.contains("periodActuals.load(tenantId, b.getFarmId(), b.getPeriodStart(), b.getPeriodEnd())"));
        assertTrue(s.contains("profitability.farm(tenantId, b.getFarmId(), b.getSeasonId())"));
        assertTrue(s.contains("budgets.findForPeriodWithStatus"));
        assertTrue(s.contains("budgets.maxPeriodRevision(tenantId, farmId, req.periodStart(), req.periodEnd()) + 1"));
        assertTrue(s.contains("budgets.maxPeriodRevision(tenantId, old.getFarmId(), old.getPeriodStart(), old.getPeriodEnd()) + 1"));
        assertTrue(s.contains("openBudget(tenantId, b, AgBudgetRules.APPROVED).ifPresent(old -> {"));
        assertTrue(s.contains("AgBudget.createPeriod("));
        assertFalse(code("domain/model/AgBudget.java").toLowerCase().contains("actual"));
        String l = code("application/internal/AgPeriodActualsService.java");
        assertTrue(l.contains("sumByTargetAndCategoryBetween(tenantId, farmId, from, to)"));
        assertTrue(l.contains("sales.revenueBetween(tenantId, farmId, from, to)"));
        assertTrue(l.contains("feed.sumCostBetweenForFarm(tenantId, farmId, from, to)"));
        assertTrue(l.contains("health.sumCostBetweenForFarm(tenantId, farmId, from, to)"));
        assertTrue(code("application/internal/AgSalesAllocationService.java").contains("findActiveForFarmBetween(tenantId, farmId, from, to,"));
    }

    @Test
    @DisplayName("the create request takes a season or dates, and the summary says which kind it is")
    void dtos() throws IOException {
        String d = code("dto/BudgetDtos.java");
        assertTrue(d.contains("record Create(UUID seasonId, LocalDate periodStart, LocalDate periodEnd,"));
        assertTrue(d.contains("record Summary(UUID id, UUID farmId, String kind, UUID seasonId, String seasonName, LocalDate periodStart, LocalDate periodEnd,"));
    }
}
