package za.co.handyflow.platform.admin.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import za.co.handyflow.platform.admin.domain.repository.AdminAuditLogRepository;
import za.co.handyflow.platform.admin.dto.PlatformInboxDtos.Staff;
import za.co.handyflow.platform.desk.DeskPlatformFacade;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Mocks only: the SQL itself is not run here. */
class PlatformInboxServiceTest {

    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    DeskPlatformFacade desk = mock(DeskPlatformFacade.class);
    PlatformInboxLog log = mock(PlatformInboxLog.class);
    AdminAuditLogRepository audit = mock(AdminAuditLogRepository.class);
    PlatformInboxService service = new PlatformInboxService(jdbc, desk, log, audit);

    UUID adminId = UUID.randomUUID(), ticketId = UUID.randomUUID(), tenantId = UUID.randomUUID(), fileId = UUID.randomUUID();
    Staff staff;

    @SuppressWarnings({"unchecked", "rawtypes"})
    void staffIs(String role, boolean files) {
        staff = new Staff(adminId, "a@handyflow.test", "Alex Agent", role, files);
        when(jdbc.query(contains("platform_inbox_grants"), any(RowMapper.class), any(Object[].class))).thenReturn(List.of(staff));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @BeforeEach
    void setUp() {
        staffIs("SUPPORT", false);
        DeskPlatformFacade.Summary s = new DeskPlatformFacade.Summary(ticketId, tenantId, "HD-2026-000001", "Subject", "NORMAL", "OPEN",
                false, "Req", Instant.now(), Instant.now(), null);
        when(desk.detail(ticketId)).thenReturn(Optional.of(new DeskPlatformFacade.Detail(s, "d", "r@x.test", null, null, List.of(), List.of())));
    }

    @Test
    void noGrantMeansForbiddenAndIsLogged() {
        when(jdbc.query(contains("platform_inbox_grants"), any(RowMapper.class), any(Object[].class))).thenReturn(List.of());
        assertThatThrownBy(() -> service.requireAccess(adminId, "a@x", "1.2.3.4"))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("do not have access");
        verify(log).record(eq(adminId), eq("a@x"), isNull(), isNull(), eq("ACCESS_DENIED"), any(), any(), eq("1.2.3.4"));
        verifyNoInteractions(desk);
    }

    @Test
    void financeRoleIsRefusedEvenWithAGrantRow() {
        staffIs("FINANCE", false);
        assertThatThrownBy(() -> service.requireAccess(adminId, "a@x", "ip")).isInstanceOf(HandyFlowException.class);
        verifyNoInteractions(desk);
    }

    @Test
    void replyGoesThroughTheFacadeAndIsLogged() {
        service.reply(adminId, "a@x", "ip", ticketId, "We are on it");
        verify(desk).reply(ticketId, "HandyFlow Support (Alex Agent)", "We are on it");
        verify(log).record(eq(adminId), any(), eq(tenantId), eq(ticketId), eq("REPLY"), any(), any(), eq("ip"));
        verify(audit).save(any());
    }

    @Test
    void filesNeedTheFileGrant() {
        assertThatThrownBy(() -> service.downloadFile(adminId, "a@x", "ip", ticketId, fileId, "Customer asked us to look"))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("permission");
        verify(desk, never()).attachment(any(), any(), any());
        verify(log).record(eq(adminId), any(), eq(tenantId), eq(ticketId), eq("ATTACHMENT_DENIED"), any(), any(), any());
    }

    @Test
    void filesNeedAWrittenReason() {
        staffIs("SUPPORT", true);
        assertThatThrownBy(() -> service.downloadFile(adminId, "a@x", "ip", ticketId, fileId, "no"))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("reason");
        verify(desk, never()).attachment(any(), any(), any());
    }

    @Test
    void permittedFileOpenIsLoggedWithTheReason() {
        staffIs("SUPPORT", true);
        when(desk.attachment(ticketId, fileId, "Alex Agent")).thenReturn(new DeskPlatformFacade.FileContent("a.pdf", "application/pdf", new byte[]{1}));
        var f = service.downloadFile(adminId, "a@x", "ip", ticketId, fileId, "Customer asked us to check the invoice");
        assertThat(f.name()).isEqualTo("a.pdf");
        verify(log).record(eq(adminId), any(), eq(tenantId), eq(ticketId), eq("ATTACHMENT_DOWNLOAD"), eq("Customer asked us to check the invoice"), eq("a.pdf"), any());
    }

    @Test
    void escalationNeedsLevelAndReason() {
        assertThatThrownBy(() -> service.escalate(adminId, "a@x", "ip", ticketId, "NONE", "A proper reason here"))
                .isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> service.escalate(adminId, "a@x", "ip", ticketId, "TIER2", "meh"))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("why");
    }

    @Test
    void onlySuperadminManagesGrants() {
        assertThatThrownBy(() -> service.grants(adminId, "a@x", "ip")).isInstanceOf(HandyFlowException.class);
        assertThatThrownBy(() -> service.grant(adminId, "a@x", "ip", UUID.randomUUID(), true)).isInstanceOf(HandyFlowException.class);
        verify(jdbc, never()).update(contains("INSERT INTO platform_inbox_grants"), any(Object[].class));
    }

    @Test
    void cannotRevokeYourself() {
        staffIs("SUPERADMIN", false);
        assertThatThrownBy(() -> service.revoke(adminId, "a@x", "ip", adminId)).isInstanceOf(HandyFlowException.class);
    }

    @Test
    void ticketOutsideTheInboxIsNotFound() {
        UUID other = UUID.randomUUID();
        when(desk.detail(other)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.resolve(adminId, "a@x", "ip", other))
                .isInstanceOf(HandyFlowException.class).hasMessageContaining("not found");
        verify(desk, never()).resolve(any());
    }
}
