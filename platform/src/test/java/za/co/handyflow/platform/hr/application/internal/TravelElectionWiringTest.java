package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** The travel allowance election is wired into the pay run, the rights and the migration (audit 3.3). */
class TravelElectionWiringTest {

    private static final String MAIN = "src/main/java/za/co/handyflow/platform/hr/";

    private static String read(String p) throws IOException { return Files.readString(Path.of(p)); }

    @Test
    void thePayRunUsesTheEmployeesOwnShareOnlyWhenThereIsTravelPay() throws IOException {
        String s = read(MAIN + "application/internal/PayrollService.java");
        assertThat(s.contains("travelElections.shares(tenantId)")).isTrue();
        assertThat(s.contains("travel.signum() > 0 ? travelShares.get(emp.getId()) : null")).isTrue();
        assertThat(s.contains("engine.calculate(emp, rules.withTravelTaxablePct(ownTravelShare),")).isTrue();
        assertThat(s.contains("Autowired(required = false)\n    TravelElectionService travelElections;")).isTrue();
    }

    @Test
    void readingNeedsPayrollReadAndChangingNeedsConfigure() throws IOException {
        String s = read(MAIN + "api/TravelElectionController.java");
        int get = s.indexOf("@GetMapping"), put = s.indexOf("@PutMapping");
        assertThat(s.substring(get, put).contains("PayrollAccess).canRead(authentication)")).isTrue();
        assertThat(s.substring(put).contains("PayrollAccess).canConfigure(authentication)")).isTrue();
    }

    @Test
    void everyChangeIsRecordedWithItsReasonAndTheHistoryCannotBeEdited() throws IOException {
        String svc = read(MAIN + "application/internal/TravelElectionService.java");
        assertThat(svc.contains("INSERT INTO hr_travel_election_history")).isTrue();
        assertThat(svc.contains("TravelElectionRules.reasonProblem(reason)")).isTrue();
        assertThat(svc.contains("That employee was not found.")).isTrue();
        String sql = read("src/main/resources/db/migration/V1457__hr_travel_election.sql");
        assertThat(sql.contains("BEFORE UPDATE OR DELETE ON hr_travel_election_history")).isTrue();
        assertThat(sql.contains("CHECK (taxable_pct > 0 AND taxable_pct <= 1)")).isTrue();
    }

    @Test
    void noPercentageIsSuppliedByTheCode() throws IOException {
        String rules = read(MAIN + "domain/model/TravelElectionRules.java");
        int literals = rules.split("BigDecimal\\.valueOf\\(|new BigDecimal\\(", -1).length - 1;
        assertThat(literals).isEqualTo(1); // only the 100 that turns percent into a fraction
    }
}
