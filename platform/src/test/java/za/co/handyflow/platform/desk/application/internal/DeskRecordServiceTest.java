package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import za.co.handyflow.platform.audittrail.application.AuditTrailFacade;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.DeskRecordDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.usage.DeskUsageFacade;

import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Mocks only; no database. */
class DeskRecordServiceTest {

    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    DeskTicketRepository tickets = mock(DeskTicketRepository.class);
    AuditTrailFacade audit = mock(AuditTrailFacade.class);
    DeskUsageFacade usage = mock(DeskUsageFacade.class);
    DeskRecordService service = new DeskRecordService(jdbc, tickets, audit, usage);
    TenantId tenant = TenantId.generate();
    UUID me = UUID.randomUUID(), approver = UUID.randomUUID(), recordId = UUID.randomUUID();

    static String code(Throwable e) { return ((HandyFlowException) e).getErrorCode(); }

    /** Makes the record lookup return one row with these values. */
    @SuppressWarnings("unchecked")
    void stubRecord(String kind, String status, String approval, UUID createdBy, UUID approverId, String changeType) throws Exception {
        ResultSet rs = mock(ResultSet.class);
        when(rs.getObject("id", UUID.class)).thenReturn(recordId);
        when(rs.getString("kind")).thenReturn(kind);
        when(rs.getString("number")).thenReturn("CHG-2026-000001");
        when(rs.getString("title")).thenReturn("Move the mail server");
        when(rs.getString("status")).thenReturn(status);
        when(rs.getString("priority")).thenReturn("NORMAL");
        when(rs.getObject("created_by", UUID.class)).thenReturn(createdBy);
        when(rs.getObject("approver_id", UUID.class)).thenReturn(approverId);
        when(rs.getString("approval_status")).thenReturn(approval);
        when(rs.getString("change_type")).thenReturn(changeType);
        when(rs.getString("risk")).thenReturn("LOW");
        when(rs.getString("implementation_plan")).thenReturn("plan");
        when(rs.getString("backout_plan")).thenReturn("backout");
        when(rs.getString("test_plan")).thenReturn("test");
        when(rs.getTimestamp("planned_start")).thenReturn(Timestamp.from(Instant.parse("2026-12-10T20:00:00Z")));
        when(rs.getTimestamp("planned_end")).thenReturn(Timestamp.from(Instant.parse("2026-12-10T21:00:00Z")));
        when(rs.getTimestamp("created_at")).thenReturn(Timestamp.from(Instant.now()));
        when(rs.getTimestamp("updated_at")).thenReturn(Timestamp.from(Instant.now()));
        when(jdbc.query(startsWith("SELECT id, kind, number"), any(RowMapper.class), any(Object[].class)))
                .thenAnswer(inv -> List.of(((RowMapper<Object>) inv.getArgument(1)).mapRow(rs, 0)));
    }

    @Test
    void aBlankTitleIsRefusedBeforeAnythingIsSaved() {
        var req = new CreateRequest("PROBLEM", " ", null, null, null, null, null, null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> service.create(tenant, me, req)).satisfies(e -> assertThat(code(e)).isEqualTo("DESK_INVALID_INPUT"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aChangeNeedsTheTier() {
        doThrow(new HandyFlowException("no", org.springframework.http.HttpStatus.FORBIDDEN, "DESK_FEATURE_NOT_IN_TIER"))
                .when(usage).requireFeature(tenant, DeskUsageFacade.FEATURE_CHANGE_MANAGEMENT);
        var req = new CreateRequest("CHANGE", "Move mail", null, null, null, null, null, null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> service.create(tenant, me, req)).satisfies(e -> assertThat(code(e)).isEqualTo("DESK_FEATURE_NOT_IN_TIER"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aMajorIncidentNeedsTheTierAndASeverity() {
        var noSeverity = new CreateRequest("MAJOR_INCIDENT", "Mail down", null, "HIGH", null, null, null, null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> service.create(tenant, me, noSeverity)).satisfies(e -> assertThat(code(e)).isEqualTo("DESK_INVALID_INPUT"));
        doThrow(new HandyFlowException("no", org.springframework.http.HttpStatus.FORBIDDEN, "DESK_FEATURE_NOT_IN_TIER"))
                .when(usage).requireFeature(tenant, DeskUsageFacade.FEATURE_MAJOR_INCIDENT);
        var withSeverity = new CreateRequest("MAJOR_INCIDENT", "Mail down", null, "HIGH", "SEV1", null, null, null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> service.create(tenant, me, withSeverity)).satisfies(e -> assertThat(code(e)).isEqualTo("DESK_FEATURE_NOT_IN_TIER"));
    }

    @Test
    void aProblemNeedsNoTier() {
        var req = new CreateRequest("PROBLEM", " ", null, null, null, null, null, null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> service.create(tenant, me, req)).isInstanceOf(HandyFlowException.class);
        verifyNoInteractions(usage);
    }

    @Test
    void onlyTheNamedApproverCanDecide() throws Exception {
        stubRecord("CHANGE", "SUBMITTED", "PENDING", me, approver, "NORMAL");
        UUID stranger = UUID.randomUUID();
        assertThatThrownBy(() -> service.decide(tenant, recordId, stranger, new DecisionRequest(true, null)))
                .satisfies(e -> assertThat(code(e)).isEqualTo("DESK_APPROVAL_FORBIDDEN"));
        verify(jdbc, never()).update(startsWith("UPDATE desk_records SET status"), any(Object[].class));
    }

    @Test
    void whoRaisedAChangeCannotApproveIt() throws Exception {
        stubRecord("CHANGE", "SUBMITTED", "PENDING", me, me, "NORMAL");
        assertThatThrownBy(() -> service.decide(tenant, recordId, me, new DecisionRequest(true, null)))
                .satisfies(e -> assertThat(code(e)).isEqualTo("DESK_APPROVAL_FORBIDDEN"));
    }

    @Test
    void aRejectionNeedsAReason() throws Exception {
        stubRecord("CHANGE", "SUBMITTED", "PENDING", me, approver, "NORMAL");
        assertThatThrownBy(() -> service.decide(tenant, recordId, approver, new DecisionRequest(false, " ")))
                .satisfies(e -> assertThat(code(e)).isEqualTo("DESK_INVALID_INPUT"));
    }

    @Test
    void aChangeNotWaitingForApprovalCannotBeDecided() throws Exception {
        stubRecord("CHANGE", "DRAFT", "NOT_REQUIRED", me, approver, "NORMAL");
        assertThatThrownBy(() -> service.decide(tenant, recordId, approver, new DecisionRequest(true, null)))
                .satisfies(e -> assertThat(code(e)).isEqualTo("DESK_RECORD_TRANSITION"));
    }

    @Test
    void anApprovalIsSavedAndLogged() throws Exception {
        stubRecord("CHANGE", "SUBMITTED", "PENDING", me, approver, "NORMAL");
        when(jdbc.update(startsWith("UPDATE desk_records SET status"), any(Object[].class))).thenReturn(1);
        service.decide(tenant, recordId, approver, new DecisionRequest(true, "Go ahead"));
        verify(audit).record(eq(tenant), eq("DESK_RECORD_APPROVAL"), eq("DESK_RECORD"), eq(recordId), isNull(), any());
    }

    @Test
    void aFinishedRecordCannotBeEdited() throws Exception {
        stubRecord("CHANGE", "COMPLETED", "APPROVED", me, approver, "NORMAL");
        var req = new UpdateRequest("New title", null, null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        assertThatThrownBy(() -> service.update(tenant, recordId, me, req))
                .satisfies(e -> assertThat(code(e)).isEqualTo("DESK_RECORD_CLOSED"));
    }

    @Test
    void thePlanOfAnApprovedChangeIsLocked() throws Exception {
        stubRecord("CHANGE", "APPROVED", "APPROVED", me, approver, "NORMAL");
        var req = new UpdateRequest(null, null, null, null, null, null, null, null, null, null, "HIGH", null, null, null, null, null, null);
        assertThatThrownBy(() -> service.update(tenant, recordId, me, req))
                .satisfies(e -> assertThat(code(e)).isEqualTo("DESK_RECORD_LOCKED"));
    }

    @Test
    void aProblemCannotCarryChangeFields() throws Exception {
        stubRecord("PROBLEM", "INVESTIGATING", "NOT_REQUIRED", me, null, null);
        var req = new UpdateRequest(null, null, null, null, null, null, null, null, null, null, null, null, null, "plan", null, null, null);
        assertThatThrownBy(() -> service.update(tenant, recordId, me, req))
                .satisfies(e -> assertThat(code(e)).isEqualTo("DESK_INVALID_INPUT"));
    }

    @Test
    void aTransitionThatLostARaceIsReportedAsAConflict() throws Exception {
        stubRecord("PROBLEM", "NEW", "NOT_REQUIRED", me, null, null);
        when(jdbc.update(startsWith("UPDATE desk_records SET status"), any(Object[].class))).thenReturn(0);
        assertThatThrownBy(() -> service.transition(tenant, recordId, me, new TransitionRequest("INVESTIGATING", null)))
                .satisfies(e -> assertThat(code(e)).isEqualTo("DESK_RECORD_CONFLICT"));
    }

    @Test
    void anImpossibleMoveIsRefusedWithoutWriting() throws Exception {
        stubRecord("PROBLEM", "NEW", "NOT_REQUIRED", me, null, null);
        assertThatThrownBy(() -> service.transition(tenant, recordId, me, new TransitionRequest("CLOSED", null)))
                .satisfies(e -> assertThat(code(e)).isEqualTo("DESK_RECORD_TRANSITION"));
        verify(jdbc, never()).update(startsWith("UPDATE desk_records SET status"), any(Object[].class));
    }

    @Test
    void aLinkNeedsATicketNumberOrId() throws Exception {
        stubRecord("PROBLEM", "NEW", "NOT_REQUIRED", me, null, null);
        assertThatThrownBy(() -> service.link(tenant, recordId, me, new LinkRequest(null, " ")))
                .satisfies(e -> assertThat(code(e)).isEqualTo("DESK_INVALID_INPUT"));
    }

    @Test
    void aMissingRecordIsNotFound() {
        when(jdbc.query(anyString(), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
        assertThatThrownBy(() -> service.get(tenant, UUID.randomUUID(), me))
                .satisfies(e -> assertThat(code(e)).isEqualTo("NOT_FOUND"));
    }
}
