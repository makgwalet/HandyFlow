package za.co.handyflow.platform.desk.domain.model;

import java.util.UUID;

/**
 * The visibility rule of {@link DeskVisibility} written as a SQL condition on {@code desk_tickets t}, for counts and other
 * queries that run through JDBC instead of the ticket repository. It must say the same thing as
 * {@code DeskTicketRepository.findVisible}: ordinary tickets for managers and for people involved or in the ticket's team,
 * confidential tickets only for people involved, on the access list, or holding the confidential permission.
 */
public final class DeskVisibilitySql {

    private DeskVisibilitySql() {}

    /** Ten placeholders, filled by {@link #args}. */
    public static final String PREDICATE = "("
            + "(t.restricted = FALSE AND (? OR t.created_by = ? OR t.assigned_to = ? OR t.approver_id = ? "
            + "OR EXISTS (SELECT 1 FROM desk_team_members m WHERE m.team_id = t.team_id AND m.user_id = ?))) "
            + "OR (t.restricted = TRUE AND (? OR t.created_by = ? OR t.assigned_to = ? OR t.approver_id = ? "
            + "OR EXISTS (SELECT 1 FROM desk_ticket_access a WHERE a.ticket_id = t.id AND a.user_id = ?)))"
            + ")";

    public static final int PLACEHOLDERS = 10;

    public static Object[] args(boolean viewAll, boolean confidential, UUID userId) {
        return new Object[]{viewAll, userId, userId, userId, userId, confidential, userId, userId, userId, userId};
    }
}
