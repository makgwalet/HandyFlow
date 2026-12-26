package za.co.handyflow.platform.billing.integration;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.admin.application.internal.AdminService;
import za.co.handyflow.platform.admin.application.internal.ModuleMismatchService;
import za.co.handyflow.platform.billing.FeatureGuard;
import za.co.handyflow.platform.billing.application.internal.ModuleService;
import za.co.handyflow.platform.billing.application.internal.ModuleTrialExpiryService;
import za.co.handyflow.platform.identity.application.internal.RefreshTokenSecuritySweep;
import za.co.handyflow.platform.identity.application.internal.RefreshTokenService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * H1, H2, H5, H9 and H15 against a real database built by Flyway, so it also proves the concurrent index migrations run to the end.
 * Needs Docker; skipped, not failed, without it.
 *
 * NOT RUN where it was written (no Docker or Maven there): run it with `mvn -Dtest=BillingFixesIntegrationTest test`.
 */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class BillingFixesIntegrationTest {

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
    @Autowired AdminService admin;
    @Autowired ModuleService modules;
    @Autowired ModuleTrialExpiryService trials;
    @Autowired ModuleMismatchService mismatches;
    @Autowired FeatureGuard guard;
    @Autowired RefreshTokenService refreshTokens;
    @Autowired RefreshTokenSecuritySweep sweep;

    final UUID id = UUID.randomUUID();
    final String slug = "t" + id.toString().substring(0, 8);
    final TenantId tenant = TenantId.of(id);
    UUID adminId;

    @BeforeEach void aCompanyOnTrial() {
        adminId = jdbc.queryForObject("SELECT id FROM admin_users LIMIT 1", UUID.class);
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email) VALUES (?, ?, 'Zeta', ?, ?)", id, id, slug, slug + "@example.com");
        jdbc.update("INSERT INTO subscriptions (tenant_id, plan_id, status, pilot_ends_at, current_period_end) SELECT ?, id, 'PILOT', NOW() + interval '3 days', NOW() + interval '3 days' FROM plans WHERE name = 'ESSENTIAL'", id);
    }

    private void oldRecord(String key) {
        jdbc.update("INSERT INTO module_subscriptions (tenant_id, module_key, status, price_cents) VALUES (?, ?, 'ACTIVE', 0)", id, key);
    }

    private void module(String key, String status, String ends) {
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, trial_ends_at) VALUES (?, ?, ?, NOW() + ?::interval)", id, key, status, ends);
    }

    private boolean is(String sql) { return Boolean.TRUE.equals(jdbc.queryForObject(sql, Boolean.class, id)); }

    @Test void extendingATrialMovesTheCompanyAndItsModulesTogether() {
        module("fleet", "TRIAL", "3 days");
        admin.extendPilot(adminId, "a@b.c", slug, 7, "ip");
        assertThat(is("SELECT pilot_ends_at::date = (NOW() + interval '10 days')::date FROM subscriptions WHERE tenant_id = ?")).isTrue();
        assertThat(is("SELECT trial_ends_at::date = (NOW() + interval '10 days')::date FROM tenant_modules WHERE tenant_id = ?")).isTrue();
    }

    @Test void aTrialEndsOnItsDateAndTheJobClosesIt() {
        module("fleet", "TRIAL", "-1 hour");
        module("fuel", "TRIAL", "1 day");
        assertThat(guard.hasModuleFor(tenant, "fleet")).isFalse();
        assertThat(guard.hasModuleFor(tenant, "fuel")).isTrue();
        assertThat(guard.hasModuleFor(tenant, "bookings")).isFalse();   // ESSENTIAL's plan features list it; they no longer give access
        assertThat(modules.hasAccess(tenant, "fleet")).isFalse();
        assertThat(modules.hasAccess(tenant, "fuel")).isTrue();
        trials.endExpiredTrials();
        assertThat(jdbc.queryForObject("SELECT status FROM tenant_modules WHERE tenant_id = ? AND module_key = 'fleet'", String.class, id)).isEqualTo("CANCELLED");
        assertThat(modules.hasAccess(tenant, "fleet")).isFalse();
    }

    @Test void forceDeactivateClosesBothRecordsAndTheReportIsThenEmpty() {
        oldRecord("fleet");
        jdbc.update("INSERT INTO tenant_modules (tenant_id, module_key, status, legacy_access) VALUES (?, 'fleet', 'CANCELLED', TRUE)", id);   // what the old version left behind, kept by V1523
        assertThat(guard.hasModuleFor(tenant, "fleet")).isTrue();
        assertThat(mismatches.list()).anyMatch(r -> slug.equals(r.get("slug")) && "fleet".equals(r.get("module_key")));
        admin.forceDeactivateModule(adminId, "a@b.c", slug, "fleet", "ip");
        assertThat(jdbc.queryForObject("SELECT status FROM module_subscriptions WHERE tenant_id = ?", String.class, id)).isEqualTo("CANCELLED");
        assertThat(guard.hasModuleFor(tenant, "fleet")).isFalse();   // at once, not after the 60 seconds
        assertThat(mismatches.list()).noneMatch(r -> slug.equals(r.get("slug")));
    }

    @Test void onlyRowsThatStillDisagreeAreClosed() {
        admin.forceActivateModule(adminId, "a@b.c", slug, "fleet", "ip");
        assertThat(guard.hasModuleFor(tenant, "fleet")).isTrue();
        oldRecord("fleet");
        UUID good = jdbc.queryForObject("SELECT id FROM module_subscriptions WHERE tenant_id = ?", UUID.class, id);
        assertThat(mismatches.close(List.of(good), "checked with the customer", adminId, "a@b.c", "ip")).isZero();
    }

    @Test void oneLiveInvoicePerCompanyAndMonth() {
        // The old table is kept to read only since V1524; the rule lives on billing_invoices.
        assertThatThrownBy(() -> jdbc.update("INSERT INTO admin_tenant_invoices (invoice_number, tenant_id, tenant_name, tenant_email, period_year, period_month, period_label, subtotal, total, status) VALUES (?, ?, 'Zeta', 'z', 2026, 12, 'Dec', 1, 1, 'DRAFT')", slug, id))
                .hasMessageContaining("read only");
        String sql = "INSERT INTO billing_invoices (invoice_number, tenant_id, tenant_name, tenant_email, kind, period_start, period_label, subtotal, vat_rate, vat_amount, total, status, due_date) VALUES (?, ?, 'Zeta', 'z', 'MONTHLY', DATE '2026-12-01', 'Dec', 1, 0, 0, 1, ?, DATE '2027-01-01')";
        jdbc.update(sql, slug + "1", id, "VOID");
        jdbc.update(sql, slug + "2", id, "SENT");
        assertThatThrownBy(() -> jdbc.update(sql, slug + "3", id, "DRAFT")).isInstanceOf(DuplicateKeyException.class);
    }

    @Test void theLineItemIndexesExistAndAreUsable() {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM pg_index WHERE indisvalid AND indexrelid::regclass::text IN ('idx_invoice_line_items_invoice_sort', 'idx_quote_line_items_quote_sort')", Integer.class)).isEqualTo(2);
    }

    @Test void aSignedOutDeviceDoesNotEndTheNewSession() {
        UUID user = UUID.randomUUID();
        String old = refreshTokens.issue(user, id, null, null, null).rawToken();
        sweep.revokeAllActiveSessionsForUser(user);
        refreshTokens.issue(user, id, null, null, null);
        assertThat(catchThrowableOfType(() -> refreshTokens.refresh(old, null, null, null), HandyFlowException.class).getErrorCode()).isEqualTo("SESSION_ENDED");
        assertThat(refreshTokens.countActiveSessions(user)).isEqualTo(1);
    }
}
