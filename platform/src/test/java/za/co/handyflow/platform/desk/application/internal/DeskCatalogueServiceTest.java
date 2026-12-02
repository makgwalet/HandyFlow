package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.model.DeskCatalogueForm.Field;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.repository.DeskCommentRepository;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.ApprovalDecisionRequest;
import za.co.handyflow.platform.desk.dto.CatalogueItemRequest;
import za.co.handyflow.platform.desk.dto.CatalogueRequestBody;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.sql.ResultSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/** Catalogue item rules, request checks and the approval step (patch 0279). Mocks only. */
class DeskCatalogueServiceTest {

    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    DeskService desk = mock(DeskService.class);
    DeskTicketRepository tickets = mock(DeskTicketRepository.class);
    DeskCommentRepository comments = mock(DeskCommentRepository.class);
    EmailService email = mock(EmailService.class);
    AuditTrailFacade audit = mock(AuditTrailFacade.class);
    DeskCatalogueService service;
    TenantId tenant = TenantId.generate();
    UUID approver = UUID.randomUUID();
    UUID requesterStaff = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new DeskCatalogueService(jdbc, desk, tickets, comments, email, audit);
        when(tickets.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private DeskTicket pendingTicket(UUID createdBy) {
        DeskTicket t = DeskTicket.create(tenant, "TKT-0007", "HELPDESK", "Ann", "ann@example.com", null, null,
                "New laptop", "D", null, "NORMAL", null, createdBy);
        t.fromCatalogue(UUID.randomUUID(), approver);
        when(tickets.findByIdAndTenantId(t.getId(), tenant)).thenReturn(Optional.of(t));
        return t;
    }

    private static HandyFlowException thrown(Runnable r) {
        try { r.run(); } catch (HandyFlowException e) { return e; }
        throw new AssertionError("expected a HandyFlowException");
    }

    // ── Approval ──────────────────────────────────────────────────────────────

    @Test
    void theNamedApproverCanApprove() {
        DeskTicket t = pendingTicket(null);
        service.decide(tenant, t.getId(), approver, false, new ApprovalDecisionRequest(true, "ok"));
        assertThat(t.getApprovalStatus()).isEqualTo("APPROVED");
        assertThat(t.getStatus()).isEqualTo("OPEN");
        verify(audit).record(eq(tenant), eq("DESK_APPROVAL_APPROVED"), anyString(), eq(t.getId()), any(), any());
        verify(email).send(eq("ann@example.com"), contains("approved"), anyString());
    }

    @Test
    void someoneElseCannotDecideButAnAdminCan() {
        DeskTicket t = pendingTicket(null);
        HandyFlowException e = thrown(() -> service.decide(tenant, t.getId(), UUID.randomUUID(), false,
                new ApprovalDecisionRequest(true, null)));
        assertThat(e.getErrorCode()).isEqualTo("DESK_NOT_APPROVER");
        assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN);
        service.decide(tenant, t.getId(), UUID.randomUUID(), true, new ApprovalDecisionRequest(true, null));
        assertThat(t.getApprovalStatus()).isEqualTo("APPROVED");
    }

    @Test
    void nobodyApprovesTheirOwnRequest() {
        DeskTicket t = pendingTicket(approver);
        HandyFlowException e = thrown(() -> service.decide(tenant, t.getId(), approver, true,
                new ApprovalDecisionRequest(true, null)));
        assertThat(e.getErrorCode()).isEqualTo("DESK_SELF_APPROVAL");
        assertThat(t.getApprovalStatus()).isEqualTo("PENDING");
    }

    @Test
    void decliningNeedsAReasonAndClosesTheTicket() {
        DeskTicket t = pendingTicket(null);
        HandyFlowException e = thrown(() -> service.decide(tenant, t.getId(), approver, false,
                new ApprovalDecisionRequest(false, "   ")));
        assertThat(e.getErrorCode()).isEqualTo("DESK_APPROVAL_COMMENT_REQUIRED");
        service.decide(tenant, t.getId(), approver, false, new ApprovalDecisionRequest(false, "Over budget"));
        assertThat(t.getApprovalStatus()).isEqualTo("REJECTED");
        assertThat(t.getStatus()).isEqualTo("CLOSED");
        assertThat(t.getApprovalComment()).isEqualTo("Over budget");
    }

    @Test
    void aDecisionIsOnlyTakenOnce() {
        DeskTicket t = pendingTicket(null);
        service.decide(tenant, t.getId(), approver, false, new ApprovalDecisionRequest(true, null));
        HandyFlowException e = thrown(() -> service.decide(tenant, t.getId(), approver, false,
                new ApprovalDecisionRequest(false, "changed my mind")));
        assertThat(e.getErrorCode()).isEqualTo("DESK_NO_APPROVAL_PENDING");
        assertThat(e.getStatus()).isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void anEmailWithMarkupIsEscapedInTheDecisionMessage() {
        DeskTicket t = pendingTicket(null);
        service.decide(tenant, t.getId(), approver, false, new ApprovalDecisionRequest(false, "<script>x</script>"));
        verify(email).send(eq("ann@example.com"), anyString(), argThat(body -> !body.contains("<script>") && body.contains("&lt;script&gt;")));
    }

    @Test
    void assigningAWaitingRequestDoesNotStartIt() {
        DeskTicket t = pendingTicket(null);
        t.assign(UUID.randomUUID());
        assertThat(t.getStatus()).isEqualTo("OPEN");
    }

    // ── Items ─────────────────────────────────────────────────────────────────

    private CatalogueItemRequest item(boolean approval, UUID approverId, List<Field> form, String type) {
        return new CatalogueItemRequest("New laptop", "d", null, type, "MEDIUM", "MEDIUM", form, approval, approverId, true, true, 0);
    }

    @Test
    void anItemThatNeedsApprovalNeedsAnApprover() {
        HandyFlowException e = thrown(() -> service.saveItem(tenant, null, item(true, null, List.of(), "SERVICE_REQUEST")));
        assertThat(e.getErrorCode()).isEqualTo("DESK_APPROVER_REQUIRED");
    }

    @Test
    void anUnknownApproverIsRefused() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        HandyFlowException e = thrown(() -> service.saveItem(tenant, null, item(true, approver, List.of(), "SERVICE_REQUEST")));
        assertThat(e.getErrorCode()).isEqualTo("DESK_APPROVER_INVALID");
    }

    @Test
    void aBrokenFormIsRefusedBeforeAnythingIsSaved() {
        List<Field> dup = List.of(new Field("a", "A", "TEXT", false, null), new Field("a", "B", "TEXT", false, null));
        HandyFlowException e = thrown(() -> service.saveItem(tenant, null, item(false, null, dup, "SERVICE_REQUEST")));
        assertThat(e.getErrorCode()).isEqualTo("DESK_INVALID_FORM");
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aTypeOutsideTheProfileIsRefused() {
        HandyFlowException e = thrown(() -> service.saveItem(tenant, null, item(false, null, List.of(), "BOGUS")));
        assertThat(e.getErrorCode()).isEqualTo("DESK_TYPE_NOT_ALLOWED");
    }

    // ── Requests ──────────────────────────────────────────────────────────────

    /** Makes loadItem return one row built through the service's own row mapper. */
    @SuppressWarnings("unchecked")
    private UUID stubItem(boolean portalVisible, boolean active, String formJson) throws Exception {
        UUID id = UUID.randomUUID();
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(id);
        when(rs.getObject("tenant_id", UUID.class)).thenReturn(tenant.getValue());
        when(rs.getString("name")).thenReturn("New laptop");
        when(rs.getString("ticket_type")).thenReturn("SERVICE_REQUEST");
        when(rs.getString("impact")).thenReturn("MEDIUM");
        when(rs.getString("urgency")).thenReturn("MEDIUM");
        when(rs.getString("form_json")).thenReturn(formJson);
        when(rs.getBoolean("portal_visible")).thenReturn(portalVisible);
        when(rs.getBoolean("active")).thenReturn(active);
        when(jdbc.queryForObject(anyString(), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(inv -> ((RowMapper<?>) inv.getArgument(1)).mapRow(rs, 0));
        when(jdbc.queryForObject(eq("SELECT id::text FROM tenants WHERE slug = ?"), eq(String.class), any(Object[].class)))
                .thenReturn(tenant.getValue().toString());
        return id;
    }

    private static final String FORM = "[{\"key\":\"model\",\"label\":\"Model\",\"type\":\"SELECT\",\"required\":true,\"options\":[\"Standard\",\"Developer\"]}]";

    @Test
    void anItemNotOnThePortalCannotBeRequestedFromIt() throws Exception {
        UUID id = stubItem(false, true, FORM);
        HandyFlowException e = thrown(() -> service.requestFromPortal("acme", id,
                new CatalogueRequestBody("Ann", "ann@example.com", null, Map.of("model", "Standard"))));
        assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND);
        verifyNoInteractions(desk);
    }

    @Test
    void badAnswersCreateNoTicket() throws Exception {
        UUID id = stubItem(true, true, FORM);
        assertThatThrownBy(() -> service.requestFromPortal("acme", id,
                new CatalogueRequestBody("Ann", "ann@example.com", null, Map.of("model", "Gaming"))))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("not one of the choices");
        assertThatThrownBy(() -> service.requestFromPortal("acme", id,
                new CatalogueRequestBody("Ann", "ann@example.com", null, Map.of())))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("required");
        verifyNoInteractions(desk);
    }
}
