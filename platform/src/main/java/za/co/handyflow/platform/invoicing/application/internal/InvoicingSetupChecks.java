package za.co.handyflow.platform.invoicing.application.internal;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import za.co.handyflow.platform.shared.SetupCheck;

import java.util.UUID;

/** Two steps of the setup checklist whose records invoicing keeps: branches, and what customers owed before HandyFlow. */
@Configuration
class InvoicingSetupChecks {

    @Bean SetupCheck branchesSetupCheck(JdbcTemplate jdbc) { return check(jdbc, "BRANCHES", "SELECT EXISTS (SELECT 1 FROM inv_branch WHERE tenant_id = ?)"); }

    @Bean SetupCheck openingBalancesSetupCheck(JdbcTemplate jdbc) { return check(jdbc, "OPENING_BALANCES", "SELECT EXISTS (SELECT 1 FROM inv_opening_import WHERE tenant_id = ?)"); }

    private static SetupCheck check(JdbcTemplate jdbc, String step, String sql) {
        return new SetupCheck() {
            @Override public String step() { return step; }
            @Override public boolean done(UUID tenantId) { return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, tenantId)); }
        };
    }
}
