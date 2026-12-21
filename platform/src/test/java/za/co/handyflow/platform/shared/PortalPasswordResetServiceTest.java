package za.co.handyflow.platform.shared;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PortalPasswordResetServiceTest {

    @Mock JdbcTemplate jdbc;
    @Mock PortalUserRepository users;
    @Mock PasswordEncoder encoder;

    private PortalPasswordResetService service() { return new PortalPasswordResetService(jdbc, users, encoder); }

    private static Map<String, Object> row(UUID user, Instant expires, Timestamp used) {
        java.util.HashMap<String, Object> m = new java.util.HashMap<>();
        m.put("portal_user_id", user);
        m.put("expires_at", Timestamp.from(expires));
        m.put("used_at", used);
        return m;
    }

    @Test
    void issueStoresOnlyAHashAndReturnsALongToken() {
        String token = service().issue(UUID.randomUUID());
        assertThat(token).hasSizeGreaterThanOrEqualTo(40);
        org.mockito.ArgumentCaptor<Object> arg = org.mockito.ArgumentCaptor.forClass(Object.class);
        verify(jdbc).update(startsWith("INSERT"), any(), arg.capture(), any());
        assertThat(arg.getValue()).isEqualTo(PortalPasswordResetService.sha256(token)).isNotEqualTo(token);
    }

    @Test
    void unknownBlankUsedOrExpiredTokensAreAllRefusedTheSameWay() {
        UUID u = UUID.randomUUID();
        when(jdbc.queryForList(anyString(), eq(PortalPasswordResetService.sha256("unknown")))).thenReturn(List.of());
        when(jdbc.queryForList(anyString(), eq(PortalPasswordResetService.sha256("used")))).thenReturn(List.of(row(u, Instant.now().plusSeconds(600), Timestamp.from(Instant.now()))));
        when(jdbc.queryForList(anyString(), eq(PortalPasswordResetService.sha256("old")))).thenReturn(List.of(row(u, Instant.now().minusSeconds(5), null)));
        for (String t : new String[]{"unknown", "used", "old", "", null}) {
            assertThatThrownBy(() -> service().reset(t, "newpassword1")).isInstanceOf(HandyFlowException.class).hasMessageContaining("invalid or has expired");
        }
        verify(users, never()).save(any());
    }

    @Test
    void goodTokenChangesThePasswordAndUsesUpTheLink() {
        UUID id = UUID.randomUUID();
        PortalUser user = PortalUser.create("jo@acme.co.za", "oldhash", "Jo");
        when(jdbc.queryForList(anyString(), eq(PortalPasswordResetService.sha256("good")))).thenReturn(List.of(row(id, Instant.now().plusSeconds(600), null)));
        when(users.findById(id)).thenReturn(Optional.of(user));
        when(encoder.encode("newpassword1")).thenReturn("newhash");
        service().reset("good", "newpassword1");
        assertThat(user.getPasswordHash()).isEqualTo("newhash");
        verify(users).save(user);
        verify(jdbc).update(startsWith("UPDATE portal_password_resets SET used_at"), eq(user.getId()));
    }

    @Test
    void disabledAccountCannotReset() {
        UUID id = UUID.randomUUID();
        PortalUser user = PortalUser.create("jo@acme.co.za", "oldhash", "Jo");
        user.deactivate();
        when(jdbc.queryForList(anyString(), eq(PortalPasswordResetService.sha256("good")))).thenReturn(List.of(row(id, Instant.now().plusSeconds(600), null)));
        when(users.findById(id)).thenReturn(Optional.of(user));
        assertThatThrownBy(() -> service().reset("good", "newpassword1")).isInstanceOf(HandyFlowException.class);
        verify(users, never()).save(any());
    }
}
