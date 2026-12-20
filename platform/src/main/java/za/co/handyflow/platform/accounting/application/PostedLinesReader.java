package za.co.handyflow.platform.accounting.application;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Read only: the journal lines behind business events, found by posting key prefix (for example "property:tx-"). Another module uses it to
 * check what it posted against what it would post today. It changes nothing.
 */
@Component
@RequiredArgsConstructor
public class PostedLinesReader {

    public record PostedLine(String sourceKey, UUID entryId, String entryNumber, LocalDate entryDate, String status, String accountCode, BigDecimal debit, BigDecimal credit) {}

    private final JdbcTemplate jdbc;

    /** Every line of every non-deleted journal whose key starts with the prefix, reversed journals included (their status says so). */
    @Transactional(readOnly = true)
    public List<PostedLine> byKeyPrefix(TenantId tenantId, String prefix) {
        return jdbc.query("""
                SELECT e.source_key, e.id, e.entry_number, e.entry_date, e.status, a.account_code, l.debit_amount, l.credit_amount
                  FROM acc_journal_entries e
                  JOIN acc_journal_lines l ON l.entry_id = e.id
                  JOIN acc_accounts a ON a.id = l.account_id
                 WHERE e.tenant_id = ? AND e.deleted_at IS NULL AND e.source_key LIKE ? ESCAPE '\\'
                 ORDER BY e.source_key, l.line_order
                """, (rs, i) -> new PostedLine(rs.getString(1), (UUID) rs.getObject(2), rs.getString(3), rs.getDate(4).toLocalDate(), rs.getString(5),
                        rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8)),
                tenantId.getValue(), prefix.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
    }
}
