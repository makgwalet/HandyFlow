package za.co.handyflow.platform.desk.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.desk.domain.model.DeskInboundEmail;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.DeskAddCommentRequest;
import za.co.handyflow.platform.desk.dto.DeskCsatDtos.InboundEmail;
import za.co.handyflow.platform.desk.dto.PortalReplyResult;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;

/**
 * Turns an email reply into a customer reply on the ticket, through the same path as a portal reply (so the reopen rule,
 * the follow-up rule and the staff notifications all apply). A mail provider (or a small relay) posts each incoming message
 * to the inbound endpoint; nothing here reads a mailbox.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeskInboundEmailService {

    private final JdbcTemplate jdbc;
    private final DeskService deskService;
    private final DeskTicketRepository ticketRepo;

    @Value("${handyflow.desk.inbound-email.secret:}")
    private String secret;
    @Value("${handyflow.desk.inbound-email.domain:}")
    private String domain;
    @Value("${handyflow.desk.inbound-email.prefix:desk}")
    private String prefix;

    public boolean enabled() { return secret != null && !secret.isBlank() && domain != null && !domain.isBlank(); }

    /** Constant-time check of the shared secret the provider sends. */
    public boolean secretMatches(String given) {
        if (!enabled() || given == null) return false;
        return MessageDigest.isEqual(secret.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8));
    }

    private String record(String messageId, java.util.UUID ticketId, String outcome) {
        if (messageId != null && !messageId.isBlank()) {
            jdbc.update("INSERT INTO desk_inbound_messages (message_id, ticket_id, outcome, received_at) VALUES (?, ?, ?, NOW()) ON CONFLICT DO NOTHING",
                    cut(messageId.strip(), 500), ticketId, outcome);
        }
        return outcome;
    }

    private static String cut(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }

    /** Outcomes: ACCEPTED, DUPLICATE, AUTOMATIC, NO_TICKET, EMPTY. */
    @Transactional
    public String receive(InboundEmail in) {
        if (in == null) return "NO_TICKET";
        boolean haveId = in.messageId() != null && !in.messageId().isBlank();
        if (haveId) {
            Integer seen = jdbc.queryForObject("SELECT COUNT(*) FROM desk_inbound_messages WHERE message_id = ?", Integer.class, cut(in.messageId().strip(), 500));
            if (seen != null && seen > 0) return "DUPLICATE";
        }
        if (DeskInboundEmail.isAutomatic(in.subject(), in.autoSubmitted(), in.precedence())) return record(in.messageId(), null, "AUTOMATIC");
        String token = DeskInboundEmail.tokenFromRecipient(in.to(), prefix, domain);
        if (token == null) return record(in.messageId(), null, "NO_TICKET");
        var ticket = ticketRepo.findByPublicToken(token).orElse(null);
        if (ticket == null) return record(in.messageId(), null, "NO_TICKET");
        String body = DeskInboundEmail.newText(in.text());
        if (body.isEmpty()) return record(in.messageId(), ticket.getId(), "EMPTY");
        PortalReplyResult r = deskService.addCustomerComment(token,
                new DeskAddCommentRequest(body, false, DeskInboundEmail.authorName(in.fromName(), in.from())));
        log.info("Email reply added to ticket={} reopened={} followUp={}", ticket.getTicketNumber(), r.reopened(), r.followUpCreated());
        return record(in.messageId(), ticket.getId(), "ACCEPTED");
    }
}
