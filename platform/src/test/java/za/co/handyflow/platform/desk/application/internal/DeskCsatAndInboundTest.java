package za.co.handyflow.platform.desk.application.internal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.DeskAddCommentRequest;
import za.co.handyflow.platform.desk.dto.DeskCsatDtos.InboundEmail;
import za.co.handyflow.platform.desk.dto.DeskCsatDtos.RatingRequest;
import za.co.handyflow.platform.desk.dto.PortalReplyResult;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Mocks only; no database. */
class DeskCsatAndInboundTest {

    JdbcTemplate jdbc = mock(JdbcTemplate.class);
    DeskTicketRepository tickets = mock(DeskTicketRepository.class);
    DeskService desk = mock(DeskService.class);
    DeskCsatService csat = new DeskCsatService(jdbc, tickets);
    DeskInboundEmailService inbound = new DeskInboundEmailService(jdbc, desk, tickets);
    TenantId tenant = TenantId.generate();
    DeskTicket ticket;

    @BeforeEach
    void setUp() {
        ticket = DeskTicket.create(tenant, "HD-2026-000001", "HELPDESK", "Ann", "ann@example.com", null, null,
                "Printer", "Broken", null, "NORMAL", Instant.now().plusSeconds(3600), null);
        when(tickets.findByPublicToken(ticket.getPublicToken())).thenReturn(Optional.of(ticket));
        ReflectionTestUtils.setField(inbound, "secret", "s3cret");
        ReflectionTestUtils.setField(inbound, "domain", "mail.example.com");
        ReflectionTestUtils.setField(inbound, "prefix", "desk");
    }

    // ── ratings ───────────────────────────────────────────────────────────────

    @Test
    void anOpenTicketCannotBeRated() {
        assertThatThrownBy(() -> csat.rate(ticket.getPublicToken(), new RatingRequest(5, null)))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_CSAT_NOT_YET"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void aRatingOutsideOneToFiveIsRefused() {
        ticket.resolve();
        assertThatThrownBy(() -> csat.rate(ticket.getPublicToken(), new RatingRequest(9, null)))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("DESK_INVALID_INPUT"));
    }

    @Test
    void aResolvedTicketIsRatedAndTheRatingIsSavedAsAnUpsert() {
        ticket.resolve();
        var r = csat.rate(ticket.getPublicToken(), new RatingRequest(4, "  Quick  "));
        assertThat(r.rating()).isEqualTo(4);
        assertThat(r.comment()).isEqualTo("Quick");
        verify(jdbc).update(contains("ON CONFLICT (ticket_id)"), eq(ticket.getId()), eq(tenant.getValue()), eq(4), eq("Quick"));
    }

    @Test
    void anUnknownTokenIsNotFound() {
        assertThatThrownBy(() -> csat.rate("nope", new RatingRequest(5, null)))
                .isInstanceOfSatisfying(HandyFlowException.class, e -> assertThat(e.getErrorCode()).isEqualTo("NOT_FOUND"));
    }

    // ── inbound email ─────────────────────────────────────────────────────────

    private InboundEmail mail(String to, String text, String id) {
        return new InboundEmail("ann@example.com", "Ann", to, "Re: Update on your ticket", text, id, null, null);
    }

    @Test
    void theSecretIsRequiredAndChecked() {
        assertThat(inbound.secretMatches("s3cret")).isTrue();
        assertThat(inbound.secretMatches("wrong")).isFalse();
        assertThat(inbound.secretMatches(null)).isFalse();
        ReflectionTestUtils.setField(inbound, "secret", "");
        assertThat(inbound.enabled()).isFalse();
        assertThat(inbound.secretMatches("")).isFalse();
    }

    @Test
    void aReplyToTheTicketAddressBecomesACustomerReply() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        when(desk.addCustomerComment(eq(ticket.getPublicToken()), any())).thenReturn(PortalReplyResult.plain());
        String outcome = inbound.receive(mail("desk+" + ticket.getPublicToken() + "@mail.example.com",
                "Still broken.\n\nOn Mon, Support wrote:\n> old", "<m1@x>"));
        assertThat(outcome).isEqualTo("ACCEPTED");
        var captor = org.mockito.ArgumentCaptor.forClass(DeskAddCommentRequest.class);
        verify(desk).addCustomerComment(eq(ticket.getPublicToken()), captor.capture());
        assertThat(captor.getValue().body()).isEqualTo("Still broken.");
        assertThat(captor.getValue().authorName()).isEqualTo("Ann");
        assertThat(captor.getValue().internal()).isFalse();
    }

    @Test
    void theSameMessageTwiceIsIgnored() {
        when(jdbc.queryForObject(contains("desk_inbound_messages"), eq(Integer.class), any(Object[].class))).thenReturn(1);
        assertThat(inbound.receive(mail("desk+" + ticket.getPublicToken() + "@mail.example.com", "again", "<m1@x>"))).isEqualTo("DUPLICATE");
        verifyNoInteractions(desk);
    }

    @Test
    void automaticRepliesNeverTouchTheTicket() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        var in = new InboundEmail("a@x.com", null, "desk+" + ticket.getPublicToken() + "@mail.example.com", "Automatic reply: help", "I am away", "<m2@x>", null, null);
        assertThat(inbound.receive(in)).isEqualTo("AUTOMATIC");
        verifyNoInteractions(desk);
    }

    @Test
    void unknownAddressesAndEmptyRepliesAreNotAdded() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(0);
        assertThat(inbound.receive(mail("someone@mail.example.com", "hi", "<m3@x>"))).isEqualTo("NO_TICKET");
        assertThat(inbound.receive(mail("desk+" + ticket.getPublicToken() + "@mail.example.com", "> only a quote", "<m4@x>"))).isEqualTo("EMPTY");
        verifyNoInteractions(desk);
    }
}
