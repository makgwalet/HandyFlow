package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.util.*;

@Service
@RequiredArgsConstructor
public class PostingStatusService {

    private final JdbcTemplate jdbc;
    private final ClientAccessService access;

    /** Ids of this client's fee notes that have a ledger posting stuck in the failure queue. Empty when all is posted. */
    @Transactional(readOnly = true)
    public Set<UUID> unpostedFeeNotes(TenantId tenantId, UUID clientId) {
        UUID t = tenantId.getValue();
        Set<String> open = new HashSet<>(jdbc.queryForList(
                "SELECT source_key FROM acc_posting_failures WHERE tenant_id = ? AND status = 'OPEN'", String.class, t));
        if (open.isEmpty()) return Set.of();
        List<UUID> notes = jdbc.query("SELECT id FROM acc_fee_notes WHERE tenant_id = ? AND client_id = ?",
                (rs, n) -> rs.getObject(1, UUID.class), t, clientId);
        Map<UUID, List<UUID>> payments = new HashMap<>();
        jdbc.query("SELECT fee_note_id, id FROM acc_payments_received WHERE tenant_id = ? AND client_id = ?", rs -> {
            payments.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getObject(2, UUID.class));
        }, t, clientId);
        return PostingStatusRules.unposted(notes, payments, open);
    }

    /** Across the practice: fee notes with a stuck posting, limited to clients the caller may see. */
    @Transactional(readOnly = true)
    public Set<UUID> unpostedFeeNotes(TenantId tenantId) {
        UUID t = tenantId.getValue();
        Set<String> open = new HashSet<>(jdbc.queryForList(
                "SELECT source_key FROM acc_posting_failures WHERE tenant_id = ? AND status = 'OPEN'", String.class, t));
        if (open.isEmpty()) return Set.of();
        record Note(UUID id, UUID clientId) {}
        List<Note> notes = jdbc.query("SELECT id, client_id FROM acc_fee_notes WHERE tenant_id = ? AND status <> 'PAID'",
                (rs, n) -> new Note(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), t);
        Map<UUID, List<UUID>> payments = new HashMap<>();
        jdbc.query("SELECT fee_note_id, id FROM acc_payments_received WHERE tenant_id = ?", rs -> {
            payments.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(rs.getObject(2, UUID.class));
        }, t);
        List<Note> visible = access.visible(tenantId, notes, Note::clientId);
        return PostingStatusRules.unposted(visible.stream().map(Note::id).toList(), payments, open);
    }
}
