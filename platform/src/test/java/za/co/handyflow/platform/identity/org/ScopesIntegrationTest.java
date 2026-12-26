package za.co.handyflow.platform.identity.org;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.identity.TwoCompanies;
import za.co.handyflow.platform.identity.access.AccessExplanation;
import za.co.handyflow.platform.identity.access.RoleAssignments;
import za.co.handyflow.platform.identity.access.RoleAssignments.Give;
import za.co.handyflow.platform.identity.dto.response.AuthResponse;
import za.co.handyflow.platform.identity.onboarding.LegalDocuments;
import za.co.handyflow.platform.identity.onboarding.Registration;
import za.co.handyflow.platform.identity.org.OrgUnits.Save;
import za.co.handyflow.platform.identity.org.OrgUnits.Type;
import za.co.handyflow.platform.identity.org.OrgUnits.Unit;
import za.co.handyflow.platform.invoicing.application.internal.BranchService;
import za.co.handyflow.platform.security.application.internal.SiteScopeService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.ScopeFilter;
import za.co.handyflow.platform.shared.ScopeFilter.Source;
import za.co.handyflow.platform.shared.TenantId;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The tree of branches and sites, and roles that count only in a part of it, as Invoicing, Security and Fuel use them. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Testcontainers(disabledWithoutDocker = true)
class ScopesIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    @Autowired JdbcTemplate jdbc;
    @Autowired Registration registration;
    @Autowired LegalDocuments legal;
    @Autowired OrgUnits units;
    @Autowired RoleAssignments assignments;
    @Autowired AccessExplanation explanation;
    @Autowired ScopeFilter scopes;
    @Autowired BranchService invoicing;
    @Autowired SiteScopeService security;

    AuthResponse zeta;
    TenantId z;
    UUID owner, sipho, invoiceDurban, invoicePretoria, securityDurban, depotDurban, siteDurban, sitePretoria, siteNowhere, clerk, guard, fuel;

    @BeforeEach void aCompany() {
        zeta = TwoCompanies.company(registration, legal);
        z = TenantId.of(zeta.tenantId()); owner = zeta.userId();
        sipho = TwoCompanies.person(jdbc, zeta.tenantId(), "s" + UUID.randomUUID().toString().substring(0, 8) + "@example.com", "x", true);
        jdbc.update("DELETE FROM user_roles WHERE user_id = ?", sipho);
        invoiceDurban = branch("inv_branch", "Durban", "DBN"); invoicePretoria = branch("inv_branch", "Pretoria", "PTA");
        securityDurban = branch("security_branches", " durban", null);
        UUID securityPretoria = branch("security_branches", "Pretoria", null);
        depotDurban = branch("fuel_depots", "Durban depot", "D1");
        siteDurban = site(securityDurban); sitePretoria = site(securityPretoria); siteNowhere = site(null);
        clerk = TwoCompanies.role(jdbc, zeta.tenantId(), "INVOICE CLERK", "INVOICE_READ");
        guard = TwoCompanies.role(jdbc, zeta.tenantId(), "CONTROL ROOM", "SECURITY_READ");
        fuel = TwoCompanies.role(jdbc, zeta.tenantId(), "DISPATCHER", "FUEL_READ");
        TwoCompanies.as(jdbc, zeta.tenantId(), owner);
    }

    @AfterEach void leave() { TwoCompanies.nobody(); }

    private UUID branch(String table, String name, String code) {
        UUID id = UUID.randomUUID();
        if (code == null) jdbc.update("INSERT INTO " + table + " (id, tenant_id, name) VALUES (?, ?, ?)", id, zeta.tenantId(), name);
        else jdbc.update("INSERT INTO " + table + " (id, tenant_id, name, code) VALUES (?, ?, ?, ?)", id, zeta.tenantId(), name, code);
        return id;
    }
    private UUID site(UUID branch) {
        UUID id = UUID.randomUUID(), customer = UUID.randomUUID();
        jdbc.update("INSERT INTO customers (id, tenant_id, name) VALUES (?, ?, 'C')", customer, zeta.tenantId());
        jdbc.update("INSERT INTO security_sites (id, tenant_id, customer_id, name, branch_id) VALUES (?, ?, ?, 'Site', ?)", id, zeta.tenantId(), customer, branch);
        return id;
    }
    private Unit unit(String name) { return units.list(z).stream().filter(u -> u.name().equalsIgnoreCase(name)).findFirst().orElseThrow(); }
    private RoleAssignments.Assignment only(UUID role, String... places) { return assignments.give(z, owner, sipho, new Give(role, "x", null, null, null, java.util.Arrays.stream(places).map(p -> unit(p).id()).toList())); }
    private static void refused(String code, org.junit.jupiter.api.function.Executable what) { assertEquals(code, assertThrows(HandyFlowException.class, what).getErrorCode()); }

    @Test @DisplayName("Branches with one name become one unit, a depot is a site, and later changes follow")
    void tree() {
        assertEquals(List.of("INVOICE_BRANCH", "SECURITY_BRANCH"), unit("Durban").sources());
        assertEquals(Type.SITE, unit("Durban depot").type());
        assertEquals(3, units.list(z).size());
        jdbc.update("UPDATE fuel_depots SET name = 'Harbour depot' WHERE id = ?", depotDurban);
        assertEquals(Type.SITE, unit("Harbour depot").type());
        jdbc.update("UPDATE inv_branch SET name = 'Coast', active = FALSE WHERE id = ?", invoiceDurban);   // shared with Security, so the tree decides
        assertTrue(unit("Durban").active());
        jdbc.update("UPDATE fuel_depots SET deleted_at = now() WHERE id = ?", depotDurban);
        assertFalse(unit("Harbour depot").active());
        branch("acc_branches", "PRETORIA ", "P");
        assertEquals(3, unit("Pretoria").sources().size());
    }

    @Test @DisplayName("Nobody is limited until somebody limits them")
    void everythingAtFirst() {
        only(clerk); only(guard);
        assertEquals(List.of(), invoicing.allowedBranchIds(z, sipho));
        assertNull(security.allowedSites(z, sipho));
        assertNull(scopes.units(z, owner, "fuel"));
        assertNull(scopes.units(z, null, "fuel"));   // a job of the system
    }

    @Test @DisplayName("A role for Durban shows Durban in Invoicing, and a document of Pretoria is not found")
    void invoicing() {
        only(clerk, "Durban");
        assertEquals(List.of(invoiceDurban), invoicing.allowedBranchIds(z, sipho));
        UUID here = quote(invoiceDurban), there = quote(invoicePretoria), nowhere = quote(null);
        invoicing.requireAccess(z, sipho, "quotes", here, "Quote");
        assertThrows(ResourceNotFoundException.class, () -> invoicing.requireAccess(z, sipho, "quotes", there, "Quote"));
        assertThrows(ResourceNotFoundException.class, () -> invoicing.requireAccess(z, sipho, "quotes", nowhere, "Quote"));
        invoicing.requireAccess(z, owner, "quotes", there, "Quote");
        assertEquals(invoiceDurban, invoicing.resolveForCreate(z, sipho, null).id());
        assertThrows(IllegalArgumentException.class, () -> invoicing.resolveForCreate(z, sipho, invoicePretoria));
    }

    private UUID quote(UUID branch) {
        UUID id = UUID.randomUUID(), customer = UUID.randomUUID();
        jdbc.update("INSERT INTO customers (id, tenant_id, name) VALUES (?, ?, 'C')", customer, zeta.tenantId());
        jdbc.update("INSERT INTO quotes (id, tenant_id, customer_id, quote_number, status, branch_id) VALUES (?, ?, ?, ?, 'DRAFT', ?)", id, zeta.tenantId(), customer, "Q-" + id.toString().substring(0, 8), branch);
        return id;
    }

    @Test @DisplayName("The module's own limits and the places of the role both count; when they do not meet, nothing is left")
    void both() {
        only(clerk, "Durban", "Pretoria");
        invoicing.setUsers(z, invoicePretoria, List.of(sipho));
        assertEquals(List.of(invoicePretoria), invoicing.allowedBranchIds(z, sipho));
        assignments.change(z, owner, sipho, assignments.of(z, sipho).get(0).id(), null, null, List.of(unit("Durban").id()), "moved");
        assertEquals(List.of(ScopeFilter.NOTHING), invoicing.allowedBranchIds(z, sipho));   // not an empty list, which would mean everything
        assertThrows(ResourceNotFoundException.class, () -> invoicing.requireAccess(z, sipho, "quotes", quote(invoicePretoria), "Quote"));
    }

    @Test @DisplayName("Security shows the sites of the branch and says not found for others")
    void security() {
        only(guard, "Durban");
        assertEquals(Set.of(siteDurban), security.allowedSites(z, sipho));
        SiteScopeService.check(security, z, sipho, siteDurban);
        refused("SITE_NOT_FOUND", () -> SiteScopeService.check(security, z, sipho, sitePretoria));
        refused("SITE_NOT_FOUND", () -> SiteScopeService.check(security, z, sipho, siteNowhere));
        jdbc.update("INSERT INTO security_user_scopes (tenant_id, user_id, scope_type, scope_id) VALUES (?, ?, 'SITE', ?)", zeta.tenantId(), sipho, sitePretoria);
        assertEquals(Set.of(), security.allowedSites(z, sipho));
    }

    @Test @DisplayName("Places add up over roles of one application, do not reach another, and include what is under them")
    void adding() {
        only(fuel, "Durban");
        only(clerk, "Pretoria");
        assertEquals(Set.of(), scopes.records(z, sipho, "fuel", Source.FUEL_DEPOT));   // the depot is not under the branch yet
        units.update(z, unit("Durban depot").id(), new Save("Durban depot", null, "D1", unit("Durban").id(), null, true));
        assertEquals(Set.of(depotDurban), scopes.records(z, sipho, "fuel", Source.FUEL_DEPOT));
        assertEquals(Set.of(invoicePretoria), scopes.records(z, sipho, "invoicing", Source.INVOICE_BRANCH));
        UUID second = TwoCompanies.role(jdbc, zeta.tenantId(), "SENIOR CLERK", "INVOICE_READ");
        RoleAssignments.Assignment a = only(second, "Durban");
        assertEquals(Set.of(invoiceDurban, invoicePretoria), scopes.records(z, sipho, "invoicing", Source.INVOICE_BRANCH));
        assignments.change(z, owner, sipho, a.id(), null, null, null, "everywhere now");
        assertNull(scopes.records(z, sipho, "invoicing", Source.INVOICE_BRANCH));
        assignments.take(z, owner, sipho, a.id(), "no more");
        assertEquals(Set.of(invoicePretoria), scopes.records(z, sipho, "invoicing", Source.INVOICE_BRANCH));
    }

    @Test @DisplayName("A role that has lost all its places covers nothing, never everything")
    void lostPlaces() {
        only(clerk, "Durban");
        jdbc.update("DELETE FROM assignment_scopes");
        assertEquals(Set.of(), scopes.units(z, sipho, "invoicing"));
        assertEquals(List.of(ScopeFilter.NOTHING), invoicing.allowedBranchIds(z, sipho));
        assertEquals(Boolean.FALSE, explanation.explain(z, sipho, "INVOICE_READ").allowed());
    }

    @Test @DisplayName("Somebody limited to Durban gives roles in Durban only, and places of another company are not found")
    void givingWithinOnesOwn() {
        UUID lead = TwoCompanies.role(jdbc, zeta.tenantId(), "BRANCH LEAD", "USER_UPDATE", "INVOICE_READ");
        only(lead, "Durban");
        UUID other = TwoCompanies.person(jdbc, zeta.tenantId(), "o" + UUID.randomUUID().toString().substring(0, 8) + "@example.com", "x", true);
        TwoCompanies.as(jdbc, zeta.tenantId(), sipho);
        refused("GRANT_ABOVE_AUTHORITY", () -> assignments.give(z, sipho, other, new Give(clerk, "x", null, null, null, null)));
        refused("GRANT_ABOVE_AUTHORITY", () -> assignments.give(z, sipho, other, new Give(clerk, "x", null, null, null, List.of(unit("Pretoria").id()))));
        assertEquals("Durban", assignments.give(z, sipho, other, new Give(clerk, "x", null, null, null, List.of(unit("Durban").id()))).units().get(0).name());
        TwoCompanies.as(jdbc, zeta.tenantId(), owner);
        AuthResponse omega = TwoCompanies.company(registration, legal);
        UUID theirs = units.create(TenantId.of(omega.tenantId()), new Save("Theirs", Type.BRANCH, null, null, null, true)).id();
        refused("NOT_FOUND", () -> assignments.give(z, owner, other, new Give(fuel, "x", null, null, null, List.of(theirs))));
        refused("NOT_FOUND", () -> units.update(z, theirs, new Save("Mine", null, null, null, null, true)));
        refused("NOT_FOUND", () -> units.create(z, new Save("Under", Type.TEAM, null, theirs, null, true)));
        UUID ownerRole = jdbc.queryForObject("SELECT id FROM roles WHERE tenant_id = ? AND system_key = 'OWNER'", UUID.class, zeta.tenantId());
        refused("OWNER_HAS_NO_LIMIT", () -> assignments.give(z, owner, other, new Give(ownerRole, "x", null, null, null, List.of(unit("Durban").id()))));
    }

    @Test @DisplayName("No circles, and explain names the places")
    void circlesAndExplain() {
        Unit top = units.create(z, new Save("Coast", Type.BRANCH, null, null, null, true));
        units.update(z, unit("Durban").id(), new Save("Durban", null, null, top.id(), null, true));
        refused("ORG_UNIT_CIRCLE", () -> units.update(z, top.id(), new Save("Coast", null, null, unit("Durban").id(), null, true)));
        refused("ORG_UNIT_CIRCLE", () -> units.update(z, top.id(), new Save("Coast", null, null, top.id(), null, true)));
        only(clerk, "Coast");
        assertEquals(List.of(invoiceDurban), invoicing.allowedBranchIds(z, sipho));
        AccessExplanation.Check c = explanation.explain(z, sipho, "INVOICE_READ").checks().stream().filter(x -> x.question() == AccessExplanation.Question.SCOPE).findFirst().orElseThrow();
        assertNull(c.ok());
        assertEquals("Only in Coast and what belongs to it", c.detail());
        assertEquals("Coast", explanation.explain(z, sipho, null).applications().get(0).rights().get(0).because().get(0).units().get(0).name());
        assertEquals(1, unit("Coast").people());
    }
}
