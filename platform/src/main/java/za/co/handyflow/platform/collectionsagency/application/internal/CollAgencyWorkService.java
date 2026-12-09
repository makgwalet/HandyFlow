package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** What needs doing today on the agency's accounts. Computed from the contact log, receipts and disputes; nothing is stored. */
@Service
@RequiredArgsConstructor
public class CollAgencyWorkService {

    static final int MAX_ITEMS = 500;

    private final JdbcTemplate jdbc;

    public record Overview(List<CollAgencyWorkRules.Item> items, int total, boolean truncated, boolean mine, boolean hasCollectorProfile) {}

    static final String SQL =
            "SELECT a.id, a.client_id, a.debtor_name, a.account_reference, a.current_balance, a.status, a.placed_date, a.assigned_collector_id, "
                    + "(SELECT max(l.contact_date) FROM collagency_contact_logs l WHERE l.debtor_account_id = a.id AND l.tenant_id = a.tenant_id) AS last_contact, "
                    + "p.contact_date AS promise_contact, p.promised_payment_date, p.promised_payment_amount, "
                    + "(SELECT max(t.transaction_date) FROM collagency_trust_transactions t WHERE t.debtor_account_id = a.id AND t.tenant_id = a.tenant_id AND t.transaction_type = 'RECEIPT' "
                    + "  AND NOT EXISTS (SELECT 1 FROM collagency_trust_transactions r WHERE r.reverses_transaction_id = t.id)) AS last_receipt, "
                    + "(SELECT d.raised_date FROM collagency_disputes d WHERE d.debtor_account_id = a.id AND d.tenant_id = a.tenant_id AND d.status = 'OPEN') AS dispute_raised "
                    + "FROM collagency_debtor_accounts a "
                    + "LEFT JOIN LATERAL (SELECT l.contact_date, l.promised_payment_date, l.promised_payment_amount FROM collagency_contact_logs l "
                    + "  WHERE l.debtor_account_id = a.id AND l.tenant_id = a.tenant_id AND l.outcome = 'PROMISE_TO_PAY' AND l.promised_payment_date IS NOT NULL "
                    + "  ORDER BY l.contact_date DESC, l.created_at DESC LIMIT 1) p ON TRUE "
                    + "WHERE a.tenant_id = ? AND a.deleted_at IS NULL AND a.current_balance > 0 "
                    + "AND a.status NOT IN ('RECOVERED', 'RETURNED_TO_CLIENT', 'WRITTEN_OFF', 'CLOSED') "
                    + "AND (?::uuid IS NULL OR a.assigned_collector_id = ?::uuid)";

    /** @param mine true: only accounts assigned to the collector profile of {@code userId}. False: every account. */
    @Transactional(readOnly = true)
    public Overview overview(TenantId tenantId, UUID userId, boolean mine, int staleDays, LocalDate today) {
        UUID collector = null;
        boolean hasProfile = true;
        if (mine) {
            List<UUID> ids = jdbc.query("SELECT id FROM collagency_collectors WHERE tenant_id = ? AND user_id = ? AND deleted_at IS NULL AND active = TRUE",
                    (rs, i) -> rs.getObject(1, UUID.class), tenantId.getValue(), userId);
            if (ids.isEmpty()) return new Overview(List.of(), 0, false, true, false);
            collector = ids.get(0);
        }
        UUID c = collector;
        List<CollAgencyWorkRules.Account> accounts = jdbc.query(SQL, (rs, i) -> {
            java.sql.Date placed = rs.getDate(7), lastContact = rs.getDate(9), promiseContact = rs.getDate(10), promised = rs.getDate(11), receipt = rs.getDate(13), dispute = rs.getDate(14);
            return new CollAgencyWorkRules.Account(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6),
                    placed == null ? null : placed.toLocalDate(), lastContact == null ? null : lastContact.toLocalDate(),
                    promiseContact == null ? null : promiseContact.toLocalDate(), promised == null ? null : promised.toLocalDate(), rs.getBigDecimal(12),
                    receipt == null ? null : receipt.toLocalDate(), dispute == null ? null : dispute.toLocalDate(), rs.getObject(8, UUID.class));
        }, tenantId.getValue(), c, c);
        List<CollAgencyWorkRules.Item> all = CollAgencyWorkRules.build(accounts, today, staleDays);
        return new Overview(all.stream().limit(MAX_ITEMS).toList(), all.size(), all.size() > MAX_ITEMS, mine, hasProfile);
    }
}
