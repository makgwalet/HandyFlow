package za.co.handyflow.platform.crm.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.crm.application.internal.CustomerService;
import za.co.handyflow.platform.crm.application.internal.OpportunityService;
import za.co.handyflow.platform.crm.domain.model.CustomerType;
import za.co.handyflow.platform.crm.domain.model.LostReason;
import za.co.handyflow.platform.crm.domain.model.OpportunityStage;
import za.co.handyflow.platform.crm.dto.CreateCustomerRequest;
import za.co.handyflow.platform.crm.dto.OpportunityRequest;
import za.co.handyflow.platform.crm.dto.OpportunityStageRequest;
import za.co.handyflow.platform.shared.TenantId;

/**
 * The whole sales path against a real database: create a customer, open a deal, move it through the stages to won, and see that
 * the stage, the close time, the audit trail and the weighted forecast all agree. Also that a won deal cannot be marked lost
 * and that another business cannot see or move this one's deal.
 * Needs Docker; skipped, not failed, without it.
 *
 * NOT RUN where it was written (no Docker or Maven there): run it with `mvn -Dtest=CrmCreateToWinIntegrationTest test`.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class CrmCreateToWinIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", PG::getJdbcUrl);
        r.add("spring.datasource.username", PG::getUsername);
        r.add("spring.datasource.password", PG::getPassword);
        r.add("spring.datasource.driver-class-name", () -> "org.postgresql.Driver");
        r.add("spring.flyway.enabled", () -> "true");
        r.add("spring.jpa.hibernate.ddl-auto", () -> "none");
    }

    @Autowired JdbcTemplate jdbc;
    @Autowired CustomerService customers;
    @Autowired OpportunityService opportunities;

    final TenantId tenant = TenantId.of(UUID.randomUUID());

    private UUID newCustomer(TenantId t, String name) {
        return customers.createCustomer(t, new CreateCustomerRequest(name, name.toLowerCase().replace(' ', '.') + "@example.com", "+27821234567",
                null, null, "From the flow test", CustomerType.LEAD, null, null, Set.of())).id();
    }

    private OpportunityStageRequest to(OpportunityStage s) { return new OpportunityStageRequest(s, null, null); }

    @Test void aDealMovesFromNewToWonAndEverythingAgrees() {
        UUID customerId = newCustomer(tenant, "Flow Test Co");
        var deal = opportunities.create(tenant, new OpportunityRequest(customerId, "Roof repair", new BigDecimal("1000.00"), null, null, null));
        assertThat(deal.stage()).isEqualTo(OpportunityStage.PROSPECTING);
        assertThat(deal.closedAt()).isNull();

        opportunities.changeStage(tenant, deal.id(), to(OpportunityStage.QUALIFIED));
        opportunities.changeStage(tenant, deal.id(), to(OpportunityStage.PROPOSAL));
        var open = opportunities.summary(tenant);
        assertThat(open.openCount()).isEqualTo(1);
        assertThat(open.weightedValue().compareTo(new BigDecimal("500.00"))).isEqualTo(0); // proposal is 50%

        var won = opportunities.changeStage(tenant, deal.id(), to(OpportunityStage.WON));
        assertThat(won.stage()).isEqualTo(OpportunityStage.WON);
        assertThat(won.closedAt()).isNotNull();

        String stored = jdbc.queryForObject("SELECT stage FROM crm_opportunities WHERE id = ? AND tenant_id = ?", String.class, deal.id(), tenant.getValue());
        assertThat(stored).isEqualTo("WON");
        Integer moves = jdbc.queryForObject("SELECT count(*) FROM crm_audit_events WHERE tenant_id = ? AND entity_id = ? AND action = 'STAGE_CHANGED'", Integer.class, tenant.getValue(), deal.id());
        assertThat(moves).isEqualTo(3);
        assertThat(opportunities.summary(tenant).openCount()).isEqualTo(0); // a won deal is no longer in the open forecast
    }

    @Test void aWonDealCannotBeMarkedLostWithoutReopening() {
        UUID customerId = newCustomer(tenant, "Closed Won Ltd");
        var deal = opportunities.create(tenant, new OpportunityRequest(customerId, "Geyser", new BigDecimal("250.00"), null, null, null));
        opportunities.changeStage(tenant, deal.id(), to(OpportunityStage.WON));
        assertThatThrownBy(() -> opportunities.changeStage(tenant, deal.id(), new OpportunityStageRequest(OpportunityStage.LOST, LostReason.OTHER, "changed our mind")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("Reopen");
    }

    @Test void anotherBusinessCannotMoveThisDeal() {
        UUID customerId = newCustomer(tenant, "Private Customer");
        var deal = opportunities.create(tenant, new OpportunityRequest(customerId, "Secret deal", new BigDecimal("99.00"), null, null, null));
        TenantId other = TenantId.of(UUID.randomUUID());
        assertThatThrownBy(() -> opportunities.changeStage(other, deal.id(), to(OpportunityStage.WON))).isInstanceOf(RuntimeException.class);
        String stored = jdbc.queryForObject("SELECT stage FROM crm_opportunities WHERE id = ?", String.class, deal.id());
        assertThat(stored).isEqualTo("PROSPECTING");
        assertThat(opportunities.summary(other).openCount()).isEqualTo(0);
    }
}
