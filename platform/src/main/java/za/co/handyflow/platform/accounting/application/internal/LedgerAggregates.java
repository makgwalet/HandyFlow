package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.accounting.domain.rules.AggregateRules.Group;
import za.co.handyflow.platform.accounting.domain.rules.AggregateRules.Sums;
import za.co.handyflow.platform.accounting.dto.AccountDrillDownResponse;

import java.sql.Date;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The ledger added up in the database. A report over a few years of journals used to read every journal and line into
 * memory; these queries return one row per account (or per account and month) instead. What counts in the books is the
 * same as {@code AccJournalEntryRepository.findPostedInRange}: POSTED and REVERSED entries that are not deleted.
 */
@Component
@RequiredArgsConstructor
public class LedgerAggregates {

    private final JdbcTemplate jdbc;

    /** Before any real journal, so "from the beginning" can be bound as a date instead of a null. */
    static final LocalDate BEGINNING = LocalDate.of(1900, 1, 1);

    private static final String COUNTED = "e.status IN ('POSTED', 'REVERSED') AND e.deleted_at IS NULL";

    static final String SUMS_BY_ACCOUNT = """
            SELECT l.account_id, COALESCE(SUM(l.debit_amount), 0), COALESCE(SUM(l.credit_amount), 0)
              FROM acc_journal_lines l
              JOIN acc_journal_entries e ON e.id = l.journal_entry_id
             WHERE e.tenant_id = ? AND e.entry_date BETWEEN ? AND ? AND\s""" + COUNTED + """

             GROUP BY l.account_id""";

    static final String POSITION_GROUPS = """
            SELECT l.account_id, (e.entry_date < ?) AS before_start,
                   COALESCE(SUM(l.debit_amount), 0), COALESCE(SUM(l.credit_amount), 0)
              FROM acc_journal_lines l
              JOIN acc_journal_entries e ON e.id = l.journal_entry_id
             WHERE e.tenant_id = ? AND e.entry_date <= ? AND\s""" + COUNTED + """

             GROUP BY 1, 2""";

    static final String MONTHLY = """
            SELECT EXTRACT(YEAR FROM e.entry_date)::int, EXTRACT(MONTH FROM e.entry_date)::int, l.account_id,
                   COALESCE(SUM(l.debit_amount), 0), COALESCE(SUM(l.credit_amount), 0)
              FROM acc_journal_lines l
              JOIN acc_journal_entries e ON e.id = l.journal_entry_id
             WHERE e.tenant_id = ? AND e.entry_date BETWEEN ? AND ? AND\s""" + COUNTED + """

             GROUP BY 1, 2, 3""";

    static final String ACCOUNT_LINES = """
            SELECT e.id, e.entry_number, e.entry_date, e.description, l.description, l.debit_amount, l.credit_amount
              FROM acc_journal_lines l
              JOIN acc_journal_entries e ON e.id = l.journal_entry_id
             WHERE e.tenant_id = ? AND l.account_id = ? AND e.entry_date BETWEEN ? AND ? AND\s""" + COUNTED + """

             ORDER BY e.entry_date, e.entry_number, l.sort_order""";

    static final String ACCOUNT_LINES_LIMITED = ACCOUNT_LINES + """

             LIMIT ?""";

    /** As {@link #accountLines}, but at most {@code limit} lines (the caller asks for one more than it will show to see if there are more). */
    public List<AccountDrillDownResponse.DrillDownLine> accountLinesLimited(UUID tenantId, UUID accountId, LocalDate from, LocalDate to, int limit) {
        List<AccountDrillDownResponse.DrillDownLine> out = new ArrayList<>();
        jdbc.query(ACCOUNT_LINES_LIMITED, rs -> {
            out.add(new AccountDrillDownResponse.DrillDownLine(rs.getObject(1, UUID.class), rs.getString(2),
                    rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5),
                    rs.getBigDecimal(6), rs.getBigDecimal(7)));
        }, tenantId, accountId, Date.valueOf(from == null ? BEGINNING : from), Date.valueOf(to), limit);
        return out;
    }

    /** Debits and credits per account for entries dated {@code from} to {@code to} inclusive. */
    public Map<UUID, Sums> sumsByAccount(UUID tenantId, LocalDate from, LocalDate to) {
        Map<UUID, Sums> out = new LinkedHashMap<>();
        jdbc.query(SUMS_BY_ACCOUNT, rs -> {
            out.put(rs.getObject(1, UUID.class), new Sums(rs.getBigDecimal(2), rs.getBigDecimal(3)));
        }, tenantId, Date.valueOf(from), Date.valueOf(to));
        return out;
    }

    /** Everything up to {@code to}, split by whether it is before {@code periodStart}: the base of the trial balance and balance sheet. */
    public List<Group> positionGroups(UUID tenantId, LocalDate periodStart, LocalDate to) {
        return jdbc.query(POSITION_GROUPS,
                (rs, n) -> new Group(rs.getObject(1, UUID.class), rs.getBoolean(2), rs.getBigDecimal(3), rs.getBigDecimal(4)),
                Date.valueOf(periodStart), tenantId, Date.valueOf(to));
    }

    /** Per month, per account, for entries dated {@code from} to {@code to}. */
    public Map<YearMonth, Map<UUID, Sums>> monthly(UUID tenantId, LocalDate from, LocalDate to) {
        Map<YearMonth, Map<UUID, Sums>> out = new LinkedHashMap<>();
        jdbc.query(MONTHLY, rs -> {
            out.computeIfAbsent(YearMonth.of(rs.getInt(1), rs.getInt(2)), k -> new LinkedHashMap<>())
                    .put(rs.getObject(3, UUID.class), new Sums(rs.getBigDecimal(4), rs.getBigDecimal(5)));
        }, tenantId, Date.valueOf(from), Date.valueOf(to));
        return out;
    }

    /** The journal lines on one account, oldest first, for the drill-down from a report line. */
    public List<AccountDrillDownResponse.DrillDownLine> accountLines(UUID tenantId, UUID accountId, LocalDate from, LocalDate to) {
        List<AccountDrillDownResponse.DrillDownLine> out = new ArrayList<>();
        jdbc.query(ACCOUNT_LINES, rs -> {
            out.add(new AccountDrillDownResponse.DrillDownLine(rs.getObject(1, UUID.class), rs.getString(2),
                    rs.getDate(3).toLocalDate(), rs.getString(4), rs.getString(5),
                    rs.getBigDecimal(6), rs.getBigDecimal(7)));
        }, tenantId, accountId, Date.valueOf(from == null ? BEGINNING : from), Date.valueOf(to));
        return out;
    }
}
