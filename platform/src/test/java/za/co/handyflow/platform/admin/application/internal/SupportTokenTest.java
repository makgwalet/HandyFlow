package za.co.handyflow.platform.admin.application.internal;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.admin.PlatformStaffFacade;
import za.co.handyflow.platform.admin.application.internal.SupportSessions.Session;
import za.co.handyflow.platform.shared.EmailService;
import za.co.handyflow.platform.shared.JwtService;
import za.co.handyflow.platform.shared.ModulePaths;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The token of a support session: read-only rights by name, the session it belongs to, and no longer life than the session. */
class SupportTokenTest {

    private static final String SECRET = "test-secret-key-must-be-at-least-256-bits-long-for-hs256!!";

    @Test @DisplayName("The token names its session, carries the reading rights and ends with the session")
    void token() {
        UUID id = UUID.randomUUID(), tenant = UUID.randomUUID();
        Instant until = Instant.now().plus(30, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        when(jdbc.queryForList(contains("SET code_hash = NULL"), eq(UUID.class), any(Object[].class))).thenReturn(List.of(id));
        when(jdbc.query(any(String.class), any(RowMapper.class), eq(id))).thenReturn(List.of(new Session(id, "SUPPORT", "OPEN", tenant, "Fast Print", "fastprint", UUID.randomUUID(), "sam@handyflow.co.za", "HF-1", "why", List.of("crm"), List.of(), 30,
                Instant.now(), Instant.now(), until, null, null, null, null, null, 0, null, null, null, null, null, true)));
        when(jdbc.queryForList(contains("is_read_only"), eq(String.class))).thenReturn(List.of("INVOICE_READ", "USER_READ"));
        SupportSessions sessions = new SupportSessions(jdbc, mock(ModulePaths.class), mock(PlatformStaffFacade.class), mock(EmailService.class));
        ReflectionTestUtils.setField(sessions, "companyTokenSecret", SECRET);

        SupportSessions.View v = sessions.exchange("c".repeat(43));

        JwtService jwt = new JwtService(SECRET, 900_000L);
        assertThat(jwt.isTokenValid(v.token())).isTrue();
        assertThat(jwt.isImpersonation(v.token())).isTrue();
        assertThat(jwt.extractTenantId(v.token())).isEqualTo(tenant.toString());
        assertThat(jwt.extractPermissions(v.token())).containsExactlyInAnyOrder("INVOICE_READ", "USER_READ");
        assertThat(jwt.extractAllClaims(v.token()).get("sessionId", String.class)).isEqualTo(id.toString());
        assertThat(jwt.extractAllClaims(v.token()).getExpiration().toInstant()).isEqualTo(until);
        assertThat(v.hidden()).containsExactlyInAnyOrder("HEALTH", "PAYROLL", "IDENTITY");
    }
}
