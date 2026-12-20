package za.co.handyflow.platform.property.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.HandyFlowException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Handing an arrears lease to a collector or attorney (PR-24). It records who, when and how much, and builds a pack of what was already sent.
 * It does not open a case in Debt Collection: cases there are built on invoices, and rent charges are not invoices.
 */
@Service
@RequiredArgsConstructor
public class PropertyHandoverService {

    public record Handover(UUID id, String status, String handedTo, String reference, BigDecimal amountOwing, String note, OffsetDateTime handedAt, OffsetDateTime closedAt, String closedNote) {}
    public record Pack(String lessee, String unit, BigDecimal overdue, long daysOverdue, List<String> noticesSent, List<String> reminders) {}
    public record Request(String handedTo, String reference, String note) {}

    private final JdbcTemplate jdbc;
    private final LedgerService ledger;
    private final NoticeService notices;

    @Transactional(readOnly = true)
    public List<Handover> list(TenantId t, UUID leaseId) {
        ledger.lease(t, leaseId);
        return jdbc.query("SELECT id, status, handed_to, reference, amount_owing, note, handed_at, closed_at, closed_note FROM lease_collection_handovers WHERE lease_id = ? AND tenant_id = ? ORDER BY handed_at DESC",
                (rs, i) -> new Handover(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6),
                        rs.getObject(7, OffsetDateTime.class), rs.getObject(8, OffsetDateTime.class), rs.getString(9)), leaseId, t.getValue());
    }

    /** What would go to the collector today. Read only. */
    @Transactional(readOnly = true)
    public Pack pack(TenantId t, UUID leaseId) {
        var row = ledger.arrears(t, LocalDate.now()).stream().filter(a -> a.leaseId().equals(leaseId)).findFirst()
                .orElseThrow(() -> new HandyFlowException("This lease has no overdue amount, so there is nothing to hand over.", HttpStatus.CONFLICT, "NO_ARREARS"));
        List<String> sent = new ArrayList<>();
        for (var n : notices.notices(t, leaseId)) sent.add(n.givenOn() + " · " + n.type() + (n.number() == null ? "" : " " + n.number()) + " · " + n.channel());
        List<String> rem = jdbc.queryForList("SELECT to_char(created_at, 'YYYY-MM-DD') || ' · ' || kind || ' · ' || subject FROM lease_messages WHERE lease_id = ? AND tenant_id = ? AND status = 'SENT' ORDER BY created_at DESC LIMIT 20",
                String.class, leaseId, t.getValue());
        return new Pack(row.lessee(), row.unit(), row.overdue(), row.oldestDaysOverdue(), sent, rem);
    }

    @Transactional
    public Handover handOver(TenantId t, UUID leaseId, Request r, UUID user) {
        if (r.handedTo() == null || r.handedTo().trim().length() < 2) throw new HandyFlowException("Say who the lease is handed to.", HttpStatus.BAD_REQUEST, "HANDOVER");
        Pack p = pack(t, leaseId);
        UUID id = UUID.randomUUID();
        try {
            jdbc.update("INSERT INTO lease_collection_handovers (id, tenant_id, lease_id, handed_to, reference, amount_owing, note, handed_by) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    id, t.getValue(), leaseId, r.handedTo().trim(), blank(r.reference()), p.overdue(), blank(r.note()), user);
        } catch (org.springframework.dao.DuplicateKeyException e) {
            throw new HandyFlowException("This lease is already handed over. Close that hand-over first.", HttpStatus.CONFLICT, "HANDOVER_OPEN");
        }
        return list(t, leaseId).stream().filter(h -> h.id().equals(id)).findFirst().orElseThrow();
    }

    @Transactional
    public List<Handover> close(TenantId t, UUID leaseId, UUID id, boolean settled, String note) {
        ledger.lease(t, leaseId);
        int n = jdbc.update("UPDATE lease_collection_handovers SET status = ?, closed_at = now(), closed_note = ? WHERE id = ? AND lease_id = ? AND tenant_id = ? AND status = 'HANDED'",
                settled ? "SETTLED" : "WITHDRAWN", blank(note), id, leaseId, t.getValue());
        if (n == 0) throw new HandyFlowException("That hand-over is already closed.", HttpStatus.CONFLICT, "HANDOVER_CLOSED");
        return list(t, leaseId);
    }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }
}
