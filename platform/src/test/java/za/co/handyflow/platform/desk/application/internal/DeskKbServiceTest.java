package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.KbArticleRequest;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Knowledge base: only published public articles reach customers; lifecycle and search (patch 0281). Mocks only. */
class DeskKbServiceTest {

    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    DeskService desk = mock(DeskService.class);
    DeskTicketRepository tickets = mock(DeskTicketRepository.class);
    AuditTrailFacade audit = mock(AuditTrailFacade.class);
    DeskKbService service;
    TenantId tenant = TenantId.generate();

    @BeforeEach
    void setUp() {
        service = new DeskKbService(jdbc, desk, tickets, audit);
        when(jdbc.queryForObject(eq("SELECT id::text FROM tenants WHERE slug = ?"), eq(String.class), any(Object[].class)))
                .thenReturn(tenant.getValue().toString());
        when(desk.currentUserName(any())).thenReturn("Sam");
    }

    private static HandyFlowException thrown(Runnable r) {
        try { r.run(); } catch (HandyFlowException e) { return e; }
        throw new AssertionError("expected a HandyFlowException");
    }

    private ResultSet rs(UUID id, String title, String summary, String body, String status, String audience) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getString("title")).thenReturn(title);
        when(rs.getString("summary")).thenReturn(summary);
        when(rs.getString("body")).thenReturn(body);
        when(rs.getString("status")).thenReturn(status);
        when(rs.getString("audience")).thenReturn(audience);
        when(rs.getString("author_name")).thenReturn("Sam");
        when(rs.getTimestamp("updated_at")).thenReturn(new Timestamp(System.currentTimeMillis()));
        return rs;
    }

    @SuppressWarnings("unchecked")
    private UUID stubOne(String status, String audience) throws Exception {
        UUID id = UUID.randomUUID();
        ResultSet r = rs(id, "Reset your password", "Steps", "Open settings", status, audience);
        when(jdbc.queryForObject(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(inv -> ((RowMapper<?>) inv.getArgument(1)).mapRow(r, 0));
        return id;
    }

    @Test
    void aDraftOrInternalArticleLooksMissingToACustomer() throws Exception {
        for (String[] c : new String[][]{{"DRAFT", "PUBLIC"}, {"ARCHIVED", "PUBLIC"}, {"PUBLISHED", "INTERNAL"}}) {
            UUID id = stubOne(c[0], c[1]);
            assertThat(thrown(() -> service.portalRead("acme", id)).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
            assertThat(thrown(() -> service.portalFeedback("acme", id, true)).getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        }
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aPublishedPublicArticleIsReadAndCounted() throws Exception {
        UUID id = stubOne("PUBLISHED", "PUBLIC");
        var a = service.portalRead("acme", id);
        assertThat(a.title()).isEqualTo("Reset your password");
        verify(jdbc).update(contains("view_count = view_count + 1"), any(Object[].class));
        service.portalFeedback("acme", id, false);
        verify(jdbc).update(contains("helpful_no = helpful_no + 1"), any(Object[].class));
    }

    @Test
    void searchRanksTheBestMatchFirstAndLeavesOutNonMatches() throws Exception {
        UUID best = UUID.randomUUID(), weak = UUID.randomUUID(), none = UUID.randomUUID();
        List<ResultSet> rows = List.of(
                rs(weak, "Printer help", "How to fix printer password prompts", "x", "PUBLISHED", "PUBLIC"),
                rs(best, "Reset your password", "Steps", "x", "PUBLISHED", "PUBLIC"),
                rs(none, "Leave policy", "Days off", "x", "PUBLISHED", "PUBLIC"));
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenAnswer(inv -> {
            RowMapper<?> m = inv.getArgument(1);
            List<Object> out = new java.util.ArrayList<>();
            for (ResultSet r : rows) out.add(m.mapRow(r, 0));
            return out;
        });
        var found = service.portalSearch("acme", "I forgot my password, how do I reset it", 10);
        assertThat(found).extracting(i -> i.id()).containsExactly(best, weak);
    }

    @Test
    void anArticleThatBreaksTheRulesIsNotSaved() {
        HandyFlowException e = thrown(() -> service.create(tenant, UUID.randomUUID(), new KbArticleRequest(" ", null, "text", null, "PUBLIC")));
        assertThat(e.getErrorCode()).isEqualTo("DESK_INVALID_INPUT");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void anArticleCannotSkipPublishingBeforeArchiving() throws Exception {
        UUID id = stubOne("DRAFT", "PUBLIC");
        HandyFlowException e = thrown(() -> service.setStatus(tenant, id, "ARCHIVED"));
        assertThat(e.getErrorCode()).isEqualTo("DESK_KB_INVALID_MOVE");
        assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(thrown(() -> service.setStatus(tenant, id, "BOGUS")).getErrorCode()).isEqualTo("DESK_INVALID_INPUT");
    }

    @Test
    void publishingIsAuditedAndStampsThePublishDate() throws Exception {
        UUID id = stubOne("DRAFT", "PUBLIC");
        service.setStatus(tenant, id, "published");
        verify(jdbc).update(contains("published_at = CASE WHEN"), any(Object[].class));
        verify(audit).record(eq(tenant), eq("DESK_KB_ARTICLE_PUBLISHED"), anyString(), eq(id), any(), any());
    }
}
