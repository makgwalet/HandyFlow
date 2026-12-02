package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.transaction.PlatformTransactionManager;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.DeskAutomationRules.Action;
import za.co.handyflow.platform.desk.dto.DeskAddCommentRequest;
import za.co.handyflow.platform.desk.dto.DeskAutomationDtos.RuleRequest;
import za.co.handyflow.platform.desk.dto.DeskAutomationDtos.RuleView;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.usage.DeskUsageFacade;

import java.sql.ResultSet;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Mocks only; no database. */
class DeskAutomationServiceTest {

    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    DeskService desk = mock(DeskService.class);
    DeskAccessService access = mock(DeskAccessService.class);
    AuditTrailFacade audit = mock(AuditTrailFacade.class);
    DeskUsageFacade usage = mock(DeskUsageFacade.class);
    PlatformTransactionManager txm = mock(PlatformTransactionManager.class);
    DeskAutomationService service = new DeskAutomationService(jdbc, desk, access, audit, usage, txm);
    TenantId tenant = TenantId.generate();
    UUID ticketId = UUID.randomUUID(), agent = UUID.randomUUID();

    static String code(Throwable e) { return ((HandyFlowException) e).getErrorCode(); }

    RuleView rule(String name, Action... actions) {
        return new RuleView(UUID.randomUUID(), name, true, 0, "TICKET_CREATED", null, null, null, null, null, null, List.of(actions), Instant.now());
    }

    void featureOn(boolean on) {
        when(usage.snapshot(tenant)).thenReturn(new DeskUsageFacade.Snapshot("2026-12", "BUSINESS", false, false, List.of(),
                List.of(new DeskUsageFacade.Feature(DeskUsageFacade.FEATURE_ADVANCED_AUTOMATION, "Automation", on))));
    }

    @SuppressWarnings("unchecked")
    void stubTicket(boolean restricted) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString(1)).thenReturn("HELPDESK");
        when(rs.getString(2)).thenReturn("INCIDENT");
        when(rs.getString(3)).thenReturn("NORMAL");
        when(rs.getString(5)).thenReturn("Printer");
        when(rs.getString(6)).thenReturn("Jammed");
        when(rs.getString(7)).thenReturn("OPEN");
        when(rs.getBoolean(8)).thenReturn(restricted);
        when(rs.getString(9)).thenReturn("HD-2026-000001");
        when(jdbc.query(startsWith("SELECT channel"), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(inv -> List.of(((RowMapper<Object>) inv.getArgument(1)).mapRow(rs, 0)));
    }

    void stubRules(RuleView... rules) {
        when(jdbc.query(contains("FROM desk_automation_rules WHERE tenant_id = ? AND active"), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(inv -> List.of(rules));
    }

    Action assign() { return new Action("ASSIGN_USER", agent, null, null, null, null); }
    Action note() { return new Action("ADD_NOTE", null, null, null, null, "Please check the printer"); }

    @BeforeEach
    void setUp() { featureOn(true); }

    @Test
    void aRuleWithoutActionsIsRefusedBeforeAnythingElse() {
        var req = new RuleRequest("R", true, 0, "TICKET_CREATED", null, null, null, null, null, null, List.of());
        assertThatThrownBy(() -> service.create(tenant, agent, req)).satisfies(e -> assertThat(code(e)).isEqualTo("DESK_INVALID_INPUT"));
        verifyNoInteractions(usage);
    }

    @Test
    void aNewRuleNeedsAdvancedAutomationInThePlan() {
        doThrow(new HandyFlowException("no", HttpStatus.FORBIDDEN, "DESK_FEATURE_NOT_IN_TIER"))
                .when(usage).requireFeature(tenant, DeskUsageFacade.FEATURE_ADVANCED_AUTOMATION);
        var req = new RuleRequest("R", true, 0, "TICKET_CREATED", null, null, null, null, null, null, List.of(note()));
        assertThatThrownBy(() -> service.create(tenant, agent, req)).satisfies(e -> assertThat(code(e)).isEqualTo("DESK_FEATURE_NOT_IN_TIER"));
        verify(jdbc, never()).update(startsWith("INSERT INTO desk_automation_rules"), any(Object[].class));
    }

    @Test
    void aRuleCannotPointAtSomeoneOutsideTheCompany() {
        when(jdbc.queryForObject(contains("FROM users"), eq(Integer.class), any(Object[].class))).thenReturn(0);
        when(jdbc.queryForObject(contains("COUNT(*) FROM desk_automation_rules"), eq(Integer.class), any(Object[].class))).thenReturn(0);
        var req = new RuleRequest("R", true, 0, "TICKET_CREATED", null, null, null, null, null, null, List.of(assign()));
        assertThatThrownBy(() -> service.create(tenant, agent, req)).satisfies(e -> assertThat(code(e)).isEqualTo("DESK_INVALID_INPUT"));
    }

    @Test
    void aMatchingRuleActsAndIsLogged() throws Exception {
        stubTicket(false);
        stubRules(rule("Route printers", assign(), note()));
        service.run(tenant, ticketId, "TICKET_CREATED", null);
        verify(desk).assignTicket(tenant, ticketId, agent);
        verify(desk).addComment(eq(tenant), eq(ticketId), any(DeskAddCommentRequest.class), eq("Automation: Route printers"));
        verify(jdbc).update(startsWith("INSERT INTO desk_automation_runs"), any(Object[].class));
    }

    @Test
    void aConfidentialTicketIsNeverTouched() throws Exception {
        stubTicket(true);
        stubRules(rule("Route", assign()));
        service.run(tenant, ticketId, "TICKET_CREATED", null);
        verifyNoInteractions(desk);
        verify(jdbc, never()).update(startsWith("INSERT INTO desk_automation_runs"), any(Object[].class));
    }

    @Test
    void rulesDoNotRunWhenThePlanNoLongerIncludesAutomation() throws Exception {
        featureOn(false);
        stubTicket(false);
        stubRules(rule("Route", assign()));
        service.run(tenant, ticketId, "TICKET_CREATED", null);
        verifyNoInteractions(desk);
    }

    @Test
    void aFailingRuleDoesNotStopTheNextOne() throws Exception {
        stubTicket(false);
        stubRules(rule("Broken", assign()), rule("Fine", note()));
        doThrow(new HandyFlowException("closed", HttpStatus.CONFLICT, "DESK_TICKET_CLOSED")).when(desk).assignTicket(tenant, ticketId, agent);
        service.run(tenant, ticketId, "TICKET_CREATED", null);
        verify(desk).addComment(eq(tenant), eq(ticketId), any(DeskAddCommentRequest.class), eq("Automation: Fine"));
        verify(jdbc, times(2)).update(startsWith("INSERT INTO desk_automation_runs"), any(Object[].class));
    }

    @Test
    void aMissingTicketDoesNothing() {
        when(jdbc.query(startsWith("SELECT channel"), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
        service.run(tenant, ticketId, "TICKET_CREATED", null);
        verifyNoInteractions(desk);
    }
}
