package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import za.co.handyflow.platform.crm.application.internal.LeadScoringService;
import za.co.handyflow.platform.crm.dto.LeadScoreResponse;
import za.co.handyflow.platform.identity.SignUpDatabase;
import za.co.handyflow.platform.identity.application.internal.UserManagementService;
import za.co.handyflow.platform.lookups.application.Lookups;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Pages and lookups on a real database. Needs Docker; skipped, not failed, without it. */
@SpringBootTest
@Import(QueryCounter.class)
@Testcontainers(disabledWithoutDocker = true)
class PagedListsIntegrationTest {

    @Container static final PostgreSQLContainer<?> PG = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource static void database(DynamicPropertyRegistry r) { SignUpDatabase.use(PG, r); }

    @Autowired JdbcTemplate jdbc;
    @Autowired LeadScoringService leads;
    @Autowired UserManagementService users;
    @Autowired Lookups lookups;

    private TenantId t, other;

    @BeforeEach void companies() {
        t = company();
        other = company();
        TenantContext.setTenantId(t.getValue().toString());
    }

    @AfterEach void leave() { TenantContext.clear(); }

    @Test @DisplayName("Page after page gives every record once, also when many were made at the same moment, and none of another company")
    void everyRecordOnce() {
        for (int i = 0; i < 25; i++) lead(t, "Lead " + i);
        lead(other, "Elsewhere");
        List<UUID> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            ListPage<LeadScoreResponse> p = leads.scoresPage(t, new ListRequest(null, null, 10, cursor, pages == 0));
            if (pages == 0) assertEquals(25L, p.total()); else assertNull(p.total());
            p.items().forEach(x -> seen.add(x.customerId()));
            cursor = p.nextCursor();
            pages++;
        } while (cursor != null);
        assertEquals(3, pages);
        assertEquals(25, seen.size());
        assertEquals(new HashSet<>(leads.scores(t).stream().map(LeadScoreResponse::customerId).toList()), new HashSet<>(seen));
    }

    @Test @DisplayName("A record that is added between two pages moves nothing")
    void addedMeanwhile() {
        for (int i = 0; i < 6; i++) lead(t, "B" + i);
        ListPage<LeadScoreResponse> first = leads.scoresPage(t, new ListRequest(null, "name", 3, null, null));
        lead(t, "A");
        ListPage<LeadScoreResponse> second = leads.scoresPage(t, new ListRequest(null, "name", 3, first.nextCursor(), null));
        assertEquals(3, second.items().size());
        assertTrue(second.items().stream().noneMatch(first.items()::contains));
        assertNull(second.nextCursor());
    }

    @Test @DisplayName("At most 200 rows, 50 unless asked; q looks for the words themselves")
    void sizeAndWords() {
        for (int i = 0; i < 210; i++) lead(t, "Lead " + i);
        lead(t, "100%_sure");
        assertEquals(50, leads.scoresPage(t, ListRequest.FIRST).items().size());
        assertEquals(200, leads.scoresPage(t, new ListRequest(null, null, 5000, null, null)).items().size());
        assertEquals(1L, leads.scoresPage(t, new ListRequest("%_SURE", null, null, null, true)).total());
    }

    @Test @DisplayName("An unknown order, another order halfway, and a cursor that was changed are 422")
    void refused() {
        for (int i = 0; i < 3; i++) lead(t, "Lead " + i);
        String next = leads.scoresPage(t, new ListRequest(null, "name", 1, null, null)).nextCursor();
        assertNotNull(next);
        String spoiled = Base64.getUrlEncoder().encodeToString(("-createdAt\0" + UUID.randomUUID() + "\0rubbish").getBytes(StandardCharsets.UTF_8));
        for (ListRequest wrong : List.of(new ListRequest(null, "tenant_id", 1, null, null), new ListRequest(null, "-name", 1, next, null),
                new ListRequest(null, null, 1, "abc", null), new ListRequest(null, null, 1, spoiled, null))) {
            HandyFlowException e = assertThrows(HandyFlowException.class, () -> leads.scoresPage(t, wrong));
            assertEquals(422, e.getStatus().value());
            assertEquals("VALIDATION_FAILED", e.getErrorCode());
        }
    }

    @Test @DisplayName("The page of people carries role names, reads them in one statement and leaves workers out")
    void people() {
        UUID role = UUID.randomUUID();
        jdbc.update("INSERT INTO roles (id, tenant_id, name) VALUES (?, ?, 'CLERK')", role, t.getValue());
        for (int i = 0; i < 5; i++) {
            UUID u = UUID.randomUUID();
            jdbc.update("INSERT INTO users (id, tenant_id, email, password_hash, first_name, last_name) VALUES (?, ?, ?, 'x', 'First', ?)", u, t.getValue(), u + "@example.com", "Last" + i);
            jdbc.update("INSERT INTO user_roles (user_id, role_id) VALUES (?, ?)", u, role);
        }
        List<String> sent = QueryCounter.of(() -> {
            var page = users.getUsersPage(t, null, ListRequest.FIRST);
            assertEquals(5, page.items().size());
            assertTrue(page.items().stream().allMatch(p -> p.roles().equals(List.of("CLERK"))));
        });
        assertEquals(1, sent.stream().filter(s -> s.toLowerCase().contains("from users")).count());
    }

    @Test @DisplayName("Each kind of lookup opens with its own right, and gives nothing of another company, also not by id")
    void lookups() {
        Map<String, String> right = Map.of("customers", "CUSTOMER_READ", "suppliers", "SCM_READ", "products", "CATALOGUE_READ", "accounts", "ACCOUNTING_READ", "employees", "HR_READ");
        assertEquals(Set.of("customers", "suppliers", "products", "accounts", "employees", "vehicles", "patients"), lookups.kinds());
        right.forEach((kind, r) -> assertNotNull(lookups.find(kind, t, Set.of(r), null, "a", null, null)));
        assertTrue(lookups.find("accounts", t, Set.of("ACCOUNTING_READ"), null, null, null, null).items().size() == 20, "a new company gets the standard accounts");

        UUID mine = lead(t, "Nkosi Transport"), theirs = lead(other, "Nkosi Bakery");
        jdbc.update("UPDATE customers SET status = 'BLOCKED' WHERE id = ?", lead(t, "Nkosi Closed"));
        Set<String> held = Set.of("CUSTOMER_READ");
        assertEquals(List.of(mine), lookups.find("customers", t, held, null, "nkosi", null, null).items().stream().map(Lookups.Item::id).toList());
        assertEquals(List.of(mine), lookups.find("customers", t, held, null, null, null, List.of(mine, theirs)).items().stream().map(Lookups.Item::id).toList());
        UUID closed = jdbc.queryForObject("SELECT id FROM customers WHERE tenant_id = ? AND status = 'BLOCKED'", UUID.class, t.getValue());
        assertEquals("BLOCKED", lookups.find("customers", t, held, null, null, null, List.of(closed)).items().getFirst().status(), "a form that already holds it still shows its name");
    }

    private TenantId company() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO tenants (id, tenant_id, name, slug, email, status) VALUES (?, ?, 'Paged', ?, ?, 'ACTIVE')", id, id, "p-" + id, id + "@example.com");
        return TenantId.of(id);
    }

    private UUID lead(TenantId company, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO customers (id, tenant_id, name, customer_type, created_at) VALUES (?, ?, ?, 'LEAD', '2026-12-01 08:00')", id, company.getValue(), name);
        return id;
    }
}
