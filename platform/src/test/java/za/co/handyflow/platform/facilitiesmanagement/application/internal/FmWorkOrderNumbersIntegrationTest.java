package za.co.handyflow.platform.facilitiesmanagement.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.facilitiesmanagement.dto.CreateFmWorkOrderRequest;
import za.co.handyflow.platform.facilitiesmanagement.dto.FmPortalRaiseRequest;
import za.co.handyflow.platform.facilitiesmanagement.dto.RaiseFmWorkRequest;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Two Facilities Management companies on one database, each from WO-00001 upward. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class FmWorkOrderNumbersIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    @Autowired JdbcTemplate jdbc;
    @Autowired FmWorkOrderService workOrders;
    @Autowired FmPortalRequestService portalRequests;
    @Autowired FmPortalQuoteService portalQuotes;
    @Autowired FmNotificationScheduler scheduler;

    private record Company(TenantId id, UUID client, UUID site, UUID portalUser, UUID quote) {}

    private Company first, second;

    @BeforeEach void companies() {
        jdbc.update("UPDATE fm_ppm_schedules SET active = false");
        first = company();
        second = company();
    }

    @AfterEach void leave() {
        TenantContext.clear();
        SecurityContextHolder.clearContext();
    }

    @Test @DisplayName("Office, planned maintenance, client portal and accepted quote: both companies get WO-00001 to WO-00005")
    void everyWayOfCreatingAWorkOrder() {
        for (Company c : List.of(first, second)) {
            office(c);
            staff(c);
            workOrders.raiseRequest(c.id, new RaiseFmWorkRequest(c.client, c.site, null, "Broken window", null, null, false, null));
            leave();
        }
        scheduler.generateDuePpmWorkOrders();
        for (Company c : List.of(first, second)) {
            portalRequests.raise(c.portalUser, c.client, new FmPortalRaiseRequest(c.site, null, "The tap in the kitchen leaks", null, false, null));
            portalQuotes.accept(c.portalUser, c.client, c.quote, null);
        }
        for (Company c : List.of(first, second)) {
            assertEquals(IntStream.rangeClosed(1, 5).mapToObj("WO-%05d"::formatted).toList(), numbers(c));
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM fm_work_orders WHERE tenant_id = ? AND category = 'PPM'", Integer.class, c.id.getValue()), "planned maintenance");
        }
    }

    @Test @DisplayName("The same number twice in one company is refused")
    void onceInsideACompany() {
        office(first);
        office(second);
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO fm_work_orders (id, tenant_id, work_order_number, client_id, site_id, category, description) VALUES (?, ?, 'WO-00001', ?, ?, 'OTHER', 'x')",
                UUID.randomUUID(), first.id.getValue(), first.client, first.site));
    }

    /** Eight threads, because each creation uses two connections for a moment and the pool has 20. NumbersPerCompanyIntegrationTest does 50 at one moment. */
    @Test @DisplayName("50 side by side: every company has each number once")
    void sideBySide() throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Future<?>> made = new ArrayList<>();
            for (int i = 0; i < 50; i++) {
                Company c = i % 2 == 0 ? first : second;
                made.add(pool.submit(() -> { try { office(c); } finally { leave(); } }));
            }
            for (Future<?> f : made) f.get();
        } finally { pool.shutdownNow(); }
        List<String> expected = IntStream.rangeClosed(1, 25).mapToObj("WO-%05d"::formatted).toList();
        assertEquals(expected, numbers(first));
        assertEquals(expected, numbers(second));
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private void office(Company c) {
        staff(c);
        workOrders.createWorkOrder(c.id, new CreateFmWorkOrderRequest(c.client, c.site, null, "CORRECTIVE", "NORMAL", "Replace a lamp", "Reception", null, null));
    }

    private void staff(Company c) {
        TenantContext.setTenantId(c.id.getValue().toString());
        TenantContext.setUserId(UUID.randomUUID().toString());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken("office", "n/a", AuthorityUtils.createAuthorityList("FACILITIESMANAGEMENT_ADMIN")));
    }

    private List<String> numbers(Company c) {
        return jdbc.queryForList("SELECT work_order_number FROM fm_work_orders WHERE tenant_id = ? ORDER BY 1", String.class, c.id.getValue());
    }

    private Company company() {
        UUID t = UUID.randomUUID(), client = UUID.randomUUID(), site = UUID.randomUUID(), asset = UUID.randomUUID(), user = UUID.randomUUID(), quote = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Facilities', ?, ?, 'ACTIVE')", t, t, "f-" + t, t + "@example.com");
        jdbc.update("INSERT INTO fm_clients (id, tenant_id, client_code, trading_name) VALUES (?, ?, 'CLI-0001', 'Client')", client, t);
        jdbc.update("INSERT INTO fm_sites (id, tenant_id, client_id, name) VALUES (?, ?, ?, 'Head office')", site, t, client);
        jdbc.update("INSERT INTO fm_assets (id, tenant_id, site_id, name, asset_type) VALUES (?, ?, ?, 'Lift', 'OTHER')", asset, t, site);
        jdbc.update("INSERT INTO fm_ppm_schedules (id, tenant_id, asset_id, task_name, frequency_days, next_due_date) VALUES (?, ?, ?, 'Service the lift', 30, CURRENT_DATE - 1)", UUID.randomUUID(), t, asset);
        jdbc.update("INSERT INTO portal_users (id, email, password_hash, full_name) VALUES (?, ?, 'x', 'Client user')", user, user + "@example.com");
        jdbc.update("INSERT INTO fm_portal_access_grants (id, tenant_id, client_id, portal_user_id, invite_email, status) VALUES (?, ?, ?, ?, ?, 'ACTIVE')", UUID.randomUUID(), t, client, user, user + "@example.com");
        jdbc.update("INSERT INTO fm_quotes (id, tenant_id, quote_number, client_id, site_id, title, status, valid_until, created_at, updated_at) VALUES (?, ?, 'FMQ-1', ?, ?, 'New pump', 'SENT', CURRENT_DATE + 30, now(), now())", quote, t, client, site);
        return new Company(TenantId.of(t), client, site, user, quote);
    }
}
