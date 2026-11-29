package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Keeps the running balance on a bank account's statement lines in date order (audit section 2).
 *
 * <p>Each line's {@code balance_after} is the opening balance plus every line up to and including it, ordered by the
 * line's date, then the time it was entered, then the order the database numbered it ({@code line_seq}). A line keyed in
 * late for an earlier date used to leave every later balance wrong, and the reconciliation reads the balance of the last
 * line as the statement balance. The same ordering is {@code BankLineRules.runningBalances}, and the two are compared on
 * a real database in the chunk's check.</p>
 *
 * <p>Call {@code flush()} on the repository first, so the new or deleted line is visible to this SQL.</p>
 */
@Component
@RequiredArgsConstructor
public class BankBalances {

    static final String CLOSING = """
            SELECT ?::numeric + COALESCE(SUM(CASE WHEN transaction_type = 'CREDIT' THEN amount ELSE -amount END), 0)
              FROM acc_bank_transactions
             WHERE tenant_id = ? AND bank_account_id = ?""";

    static final String RECOMPUTE = """
            UPDATE acc_bank_transactions t SET balance_after = x.bal
              FROM (SELECT id,
                           ?::numeric + SUM(CASE WHEN transaction_type = 'CREDIT' THEN amount ELSE -amount END)
                               OVER (ORDER BY transaction_date, created_at, line_seq
                                     ROWS BETWEEN UNBOUNDED PRECEDING AND CURRENT ROW) AS bal
                      FROM acc_bank_transactions
                     WHERE tenant_id = ? AND bank_account_id = ?) x
             WHERE t.id = x.id AND t.balance_after IS DISTINCT FROM x.bal""";

    static final String BALANCES_OF = """
            SELECT id, balance_after FROM acc_bank_transactions
             WHERE tenant_id = ? AND bank_account_id = ? AND id = ANY (?)""";

    private final JdbcTemplate jdbc;

    /** The balance after each of the given lines as the database holds it now (read after {@link #recompute}). */
    public java.util.Map<UUID, BigDecimal> balancesAfter(UUID tenantId, UUID bankAccountId, java.util.Collection<UUID> ids) {
        java.util.Map<UUID, BigDecimal> out = new java.util.HashMap<>();
        if (ids.isEmpty()) return out;
        UUID[] array = ids.toArray(new UUID[0]);
        jdbc.query(con -> {
            var ps = con.prepareStatement(BALANCES_OF);
            ps.setObject(1, tenantId);
            ps.setObject(2, bankAccountId);
            ps.setArray(3, con.createArrayOf("uuid", array));
            return ps;
        }, rs -> { out.put(rs.getObject("id", UUID.class), rs.getBigDecimal("balance_after")); });
        return out;
    }

    /** Rewrites {@code balance_after} for the account's lines and returns the closing balance (opening plus all lines). */
    public BigDecimal recompute(UUID tenantId, UUID bankAccountId, BigDecimal opening) {
        BigDecimal start = opening == null ? BigDecimal.ZERO : opening;
        jdbc.update(RECOMPUTE, start, tenantId, bankAccountId);
        BigDecimal closing = jdbc.queryForObject(CLOSING, BigDecimal.class, start, tenantId, bankAccountId);
        return closing == null ? start : closing;
    }
}
