package za.co.handyflow.platform.hr.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

/** Who may set up and use a parental leave pool, that every read and write stays inside the company, and that no statutory figure is held. */
class ParentalPoolWiringTest {
    private static String hr(String rel) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/hr/" + rel)); }
    private static int count(String s, String what) { int n = 0, i = 0; while ((i = s.indexOf(what, i)) >= 0) { n++; i += what.length(); } return n; }

    @Test
    void whoMayDoWhat() throws Exception {
        String c = hr("api/ParentalPoolController.java");
        assertThat(c.contains("MANAGE = \"hasAuthority('HR_MANAGE')\"")).isTrue();
        assertThat(c.contains("APPLY = \"hasAuthority('HR_MANAGE') and hasAuthority('LEAVE_ADJUST')\"")).isTrue();
        assertThat(count(c, "@PreAuthorize(MANAGE)") == 4).isTrue();
        assertThat(count(c, "@PreAuthorize(APPLY)") == 1).isTrue();
        assertThat(count(c, "@PreAuthorize(\"hasAnyAuthority('HR_MANAGE','HR_READ')\")") == 2).isTrue();
        assertThat(count(c, "\"Cache-Control\", \"no-store\"") == 2).isTrue();
        assertThat(c.contains("isAuthenticated()")).isFalse();
    }

    @Test
    void everyStatementIsForThisCompanyAndTheChangesAreLocked() throws Exception {
        String s = hr("application/internal/ParentalPoolService.java");
        assertThat(s.contains("WHERE tenant_id = ? AND id = ? FOR UPDATE")).isTrue();
        assertThat(count(s, "hr_parental_pool_members") >= 8).isTrue();
        assertThat(s.contains("e.tenant_id = m.tenant_id")).isTrue();
        assertThat(s.contains("SELECT count(*) FROM hr_employees WHERE tenant_id = ? AND id = ? AND deleted_at IS NULL")).isTrue();
        assertThat(s.contains("throw new IllegalStateException(\"That pool is closed.\")")).isTrue();
        assertThat(count(s, "who(actor);") == 5).isTrue();
        assertThat(s.contains("log.")).isFalse();
    }

    @Test
    void daysReachTheBalanceOnlyThroughAnOrdinaryParentalAdjustmentAfterTheShareIsRecorded() throws Exception {
        String s = hr("application/internal/ParentalPoolService.java");
        int adjust = s.indexOf("leaveService.adjust(tenantId, employeeId, new LeaveAdjustmentRequest(LeaveRules.PARENTAL, BusinessTime.sastToday(), days,");
        int mark = s.indexOf("SET applied_days = allocated_days");
        assertThat(adjust > 0 && mark > adjust).isTrue();
        assertThat(count(s, "leaveService.adjust(") == 1).isTrue();
        assertThat(s.contains("if (days.signum() == 0) throw new IllegalArgumentException(\"Nothing is left to put on this person's balance.\");")).isTrue();
        assertThat(s.contains("This person is already in an open pool.")).isTrue();
    }

    @Test
    void noStatutoryFigureIsHeld() throws Exception {
        String r = hr("domain/model/ParentalPoolRules.java");
        assertThat(r.contains("MAX_DAYS = new BigDecimal(\"365\")")).isTrue();
        assertThat(r.matches("(?s).*\\b(120|122|130|10)\\b.*")).isFalse();
    }

    @Test
    void theMigrationKeepsAnUneditableHistoryAndLimits() throws Exception {
        String m = Files.readString(Path.of("src/main/resources/db/migration/V1468__hr_parental_pools.sql"));
        assertThat(m.contains("USING ERRCODE = '23514'")).isTrue();
        assertThat(m.contains("length(btrim(reason)) >= 5")).isTrue();
        assertThat(m.contains("applied_days <= allocated_days")).isTrue();
        assertThat(m.contains("BEFORE UPDATE OR DELETE ON hr_parental_pool_history")).isTrue();
    }
}
