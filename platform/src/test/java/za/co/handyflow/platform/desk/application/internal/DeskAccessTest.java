package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantContext;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** The gate every staff route goes through. Mocks only. */
class DeskAccessTest {

    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    TenantId tenant = TenantId.generate();
    UUID me = UUID.randomUUID(), other = UUID.randomUUID();

    @AfterEach void clear() { SecurityContextHolder.clearContext(); TenantContext.clear(); }

    private DeskTicket ticket(UUID createdBy) {
        return DeskTicket.create(tenant, "HD-2026-000001", "INTERNAL", "Ann", null, null, null, "Subject", "Body",
                null, "NORMAL", Instant.now().plusSeconds(3600), createdBy);
    }

    private void signIn(String... authorities) {
        TenantContext.setUserId(me.toString());
        var auths = java.util.Arrays.stream(authorities).map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(me, null, auths));
    }

    @Test void nobodySignedInMeansASystemCallAndIsNotChecked() {
        assertThat(DeskAccess.canSee(jdbc, ticket(other))).isTrue();
    }

    @Test void anOrdinaryUserDoesNotSeeSomeoneElsesTicketAndItLooksMissing() {
        signIn("DESK_READ");
        DeskTicket t = ticket(other);
        assertThat(DeskAccess.canSee(jdbc, t)).isFalse();
        assertThatThrownBy(() -> DeskAccess.requireVisible(jdbc, tenant, t)).isInstanceOf(ResourceNotFoundException.class);
    }

    @Test void theCreatorSeesTheirOwnTicket() {
        signIn("DESK_READ");
        assertThat(DeskAccess.canSee(jdbc, ticket(me))).isTrue();
    }

    @Test void viewAllOpensOrdinaryTicketsButNotConfidentialOnes() {
        signIn("DESK_READ", "DESK_VIEW_ALL");
        DeskTicket open = ticket(other);
        assertThat(DeskAccess.canSee(jdbc, open)).isTrue();
        DeskTicket secret = ticket(other);
        secret.setRestriction(true, "HR");
        assertThat(DeskAccess.canSee(jdbc, secret)).isFalse();
    }

    @Test void theConfidentialPermissionOpensConfidentialTickets() {
        signIn("DESK_READ", "DESK_CONFIDENTIAL");
        DeskTicket secret = ticket(other);
        secret.setRestriction(true, "PAYROLL");
        assertThat(DeskAccess.canSee(jdbc, secret)).isTrue();
    }

    @Test void anAccessListEntryOpensAConfidentialTicket() {
        signIn("DESK_READ");
        DeskTicket secret = ticket(other);
        secret.setRestriction(true, "LEGAL");
        when(jdbc.queryForObject(contains("desk_ticket_access"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        assertThat(DeskAccess.canSee(jdbc, secret)).isTrue();
    }

    @Test void teamMembershipOpensAnOrdinaryTicket() {
        signIn("DESK_READ");
        DeskTicket t = ticket(other);
        t.assignTeam(UUID.randomUUID());
        when(jdbc.queryForObject(contains("desk_team_members"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        assertThat(DeskAccess.canSee(jdbc, t)).isTrue();
    }

    @Test void openingAConfidentialTicketIsLoggedAndAnOrdinaryOneIsNot() {
        signIn("DESK_READ", "DESK_CONFIDENTIAL");
        DeskTicket secret = ticket(other);
        secret.setRestriction(true, "HR");
        DeskAccess.logConfidential(jdbc, tenant, secret, "VIEW");
        verify(jdbc).update(contains("desk_confidential_access_log"), any(Object[].class));
        DeskAccess.logConfidential(jdbc, tenant, ticket(other), "VIEW");
        verifyNoMoreInteractions(jdbc);
    }
}
