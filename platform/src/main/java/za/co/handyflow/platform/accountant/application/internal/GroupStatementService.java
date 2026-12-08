package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;

/**
 * One statement for a client group: every unpaid fee note of every member the caller may see, with ageing.
 * It is a view of what is owed today, not a new invoice: each fee note stays with its own client.
 */
@Service
@RequiredArgsConstructor
public class GroupStatementService {

    public record Line(UUID feeNoteId, String invoiceNumber, LocalDate invoiceDate, LocalDate dueDate, BigDecimal total,
                       BigDecimal paid, BigDecimal credited, BigDecimal balance, int daysOverdue, String bucket) {}
    public record MemberStatement(UUID clientId, String clientName, List<Line> lines, BigDecimal balance) {}
    public record Statement(UUID groupId, String groupName, LocalDate asOf, List<MemberStatement> members,
                            BigDecimal current, BigDecimal d1to30, BigDecimal d31to60, BigDecimal d61to90, BigDecimal over90,
                            BigDecimal totalBalance, boolean someClientsHidden) {}

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;

    @Transactional(readOnly = true)
    public Statement statement(TenantId tenantId, UUID groupId, LocalDate today) {
        UUID t = tenantId.getValue();
        List<String> name = jdbc.query("SELECT name FROM acc_client_groups WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t, groupId);
        if (name.isEmpty()) throw new ResourceNotFoundException("Client group", groupId.toString());

        record C(UUID id, String name) {}
        List<C> all = jdbc.query("SELECT id, trading_name FROM acc_clients WHERE tenant_id = ? AND group_id = ? AND active AND deleted_at IS NULL ORDER BY trading_name",
                (rs, i) -> new C(rs.getObject(1, UUID.class), rs.getString(2)), t, groupId);
        List<C> visible = access.visible(tenantId, all, C::id);

        List<MemberStatement> members = new ArrayList<>();
        BigDecimal[] age = new BigDecimal[5];
        Arrays.fill(age, BigDecimal.ZERO);
        for (C c : visible) {
            List<Line> lines = openLines(t, c.id(), today);
            BigDecimal sum = BigDecimal.ZERO;
            for (Line l : lines) {
                sum = sum.add(l.balance());
                int i = switch (l.bucket()) { case GroupStatementRules.CURRENT -> 0; case GroupStatementRules.D1_30 -> 1;
                    case GroupStatementRules.D31_60 -> 2; case GroupStatementRules.D61_90 -> 3; default -> 4; };
                age[i] = age[i].add(l.balance());
            }
            members.add(new MemberStatement(c.id(), c.name(), lines, sum));
        }
        BigDecimal total = Arrays.stream(age).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Statement(groupId, name.get(0), today, members, age[0], age[1], age[2], age[3], age[4], total, visible.size() < all.size());
    }

    /** Unpaid fee notes of one client with payments and credits taken off. */
    List<Line> openLines(UUID t, UUID clientId, LocalDate today) {
        List<Line> lines = new ArrayList<>();
        jdbc.query("""
                SELECT f.id, f.invoice_number, f.invoice_date, f.due_date, f.total,
                       COALESCE((SELECT SUM(p.amount) FROM acc_payments_received p WHERE p.fee_note_id = f.id AND p.tenant_id = f.tenant_id), 0),
                       f.credited_amount
                  FROM acc_fee_notes f
                 WHERE f.tenant_id = ? AND f.client_id = ? AND f.status IN ('SENT', 'PARTIAL', 'OVERDUE')
                 ORDER BY f.due_date, f.invoice_number""", rs -> {
            BigDecimal total = rs.getBigDecimal(5), paid = rs.getBigDecimal(6), credited = rs.getBigDecimal(7);
            BigDecimal bal = GroupStatementRules.balance(total, paid, credited);
            if (bal.signum() == 0) return;
            LocalDate due = rs.getDate(4).toLocalDate();
            int days = GroupStatementRules.daysOverdue(due, today);
            lines.add(new Line(rs.getObject(1, UUID.class), rs.getString(2), rs.getDate(3).toLocalDate(), due, total, paid, credited, bal, days, GroupStatementRules.bucket(days)));
        }, t, clientId);
        return lines;
    }

    /** One client's statement: the same shape as a group's, with the client as the only member. */
    @Transactional(readOnly = true)
    public Statement clientStatement(TenantId tenantId, UUID clientId, LocalDate today) {
        access.require(tenantId, clientId);
        UUID t = tenantId.getValue();
        List<String> name = jdbc.query("SELECT trading_name FROM acc_clients WHERE tenant_id = ? AND id = ?", (rs, i) -> rs.getString(1), t, clientId);
        if (name.isEmpty()) throw new ResourceNotFoundException("Client", clientId.toString());
        List<Line> lines = openLines(t, clientId, today);
        BigDecimal[] age = new BigDecimal[5];
        Arrays.fill(age, BigDecimal.ZERO);
        for (Line l : lines) {
            int i = switch (l.bucket()) { case GroupStatementRules.CURRENT -> 0; case GroupStatementRules.D1_30 -> 1;
                case GroupStatementRules.D31_60 -> 2; case GroupStatementRules.D61_90 -> 3; default -> 4; };
            age[i] = age[i].add(l.balance());
        }
        BigDecimal total = Arrays.stream(age).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new Statement(null, name.get(0), today, List.of(new MemberStatement(clientId, name.get(0), lines, total)),
                age[0], age[1], age[2], age[3], age[4], total, false);
    }
}
