package za.co.handyflow.platform.desk.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.desk.domain.model.DeskCsatRules;
import za.co.handyflow.platform.desk.domain.model.DeskTicket;
import za.co.handyflow.platform.desk.domain.model.DeskVisibilitySql;
import za.co.handyflow.platform.desk.domain.repository.DeskTicketRepository;
import za.co.handyflow.platform.desk.dto.DeskCsatDtos.*;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;
import za.co.handyflow.platform.shared.TenantSession;

import java.util.List;
import java.util.UUID;

/** Customer satisfaction ratings: given by the customer through the portal link, read by staff. */
@Service
@RequiredArgsConstructor
public class DeskCsatService {

    private final JdbcTemplate jdbc;
    private final DeskTicketRepository ticketRepo;

    private DeskTicket byToken(String token) {
        return TenantSession.enter(ticketRepo.findByPublicToken(token)
                .orElseThrow(() -> new HandyFlowException("Ticket not found", HttpStatus.NOT_FOUND, "NOT_FOUND")), DeskTicket::getTenantId);
    }

    private TicketRating ratingOf(UUID ticketId) {
        List<TicketRating> r = jdbc.query("SELECT rating, comment, rated_at FROM desk_csat WHERE ticket_id = ?",
                (rs, i) -> new TicketRating(rs.getInt(1), rs.getString(2), rs.getTimestamp(3).toInstant()), ticketId);
        return r == null || r.isEmpty() ? null : r.get(0);
    }

    @Transactional(readOnly = true)
    public PortalRating forCustomer(String token) {
        DeskTicket t = byToken(token);
        TicketRating r = ratingOf(t.getId());
        return new PortalRating(r == null ? null : r.rating(), r == null ? null : r.comment(), DeskCsatRules.canRate(t.getStatus()));
    }

    /** Saves the customer's rating; a second rating replaces the first. */
    @Transactional
    public PortalRating rate(String token, RatingRequest req) {
        DeskTicket t = byToken(token);
        if (!DeskCsatRules.canRate(t.getStatus())) {
            throw new HandyFlowException("You can rate a request once it has been resolved", HttpStatus.CONFLICT, "DESK_CSAT_NOT_YET");
        }
        if (req == null || !DeskCsatRules.validRating(req.rating())) {
            throw new HandyFlowException("Choose a rating from 1 to 5", HttpStatus.BAD_REQUEST, "DESK_INVALID_INPUT");
        }
        String comment = DeskCsatRules.cleanComment(req.comment());
        jdbc.update("INSERT INTO desk_csat (ticket_id, tenant_id, rating, comment, rated_at) VALUES (?, ?, ?, ?, NOW()) "
                + "ON CONFLICT (ticket_id) DO UPDATE SET rating = EXCLUDED.rating, comment = EXCLUDED.comment, rated_at = NOW()",
                t.getId(), t.getTenantId().getValue(), req.rating(), comment);
        return new PortalRating(req.rating(), comment, true);
    }

    /** The rating on a ticket, for staff who may see that ticket. */
    @Transactional(readOnly = true)
    public TicketRating forStaff(TenantId tenantId, UUID ticketId) {
        DeskTicket t = ticketRepo.findByIdAndTenantId(ticketId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Ticket", ticketId.toString()));
        DeskAccess.requireVisible(jdbc, tenantId, t);
        return ratingOf(ticketId);
    }

    /** Ratings in the last 30 days, and how many tickets were resolved in that time, over the tickets this person may see. */
    @Transactional(readOnly = true)
    public CsatSummary summary(TenantId tenantId) {
        var v = DeskAccess.viewerOrSystem();
        Object[] args = new Object[1 + DeskVisibilitySql.PLACEHOLDERS];
        args[0] = tenantId.getValue();
        System.arraycopy(DeskVisibilitySql.args(v.viewAll(), v.confidential(), v.userId()), 0, args, 1, DeskVisibilitySql.PLACEHOLDERS);
        long[] d = new long[5];
        long[] resolved = new long[1];
        jdbc.query("SELECT c.rating, COUNT(*) FROM desk_csat c JOIN desk_tickets t ON t.id = c.ticket_id "
                        + "WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND c.rated_at >= NOW() - INTERVAL '30 days' AND "
                        + DeskVisibilitySql.PREDICATE + " GROUP BY c.rating",
                rs -> { d[rs.getInt(1) - 1] = rs.getLong(2); }, args);
        jdbc.query("SELECT COUNT(*) FROM desk_tickets t WHERE t.tenant_id = ? AND t.deleted_at IS NULL AND t.resolved_at >= NOW() - INTERVAL '30 days' AND "
                        + DeskVisibilitySql.PREDICATE,
                rs -> { resolved[0] = rs.getLong(1); }, args);
        long count = 0, sum = 0;
        for (int i = 0; i < 5; i++) { count += d[i]; sum += d[i] * (i + 1L); }
        return new CsatSummary(DeskCsatRules.average(sum, count), DeskCsatRules.percentSatisfied(d[3], d[4], count), count, resolved[0], d);
    }
}
