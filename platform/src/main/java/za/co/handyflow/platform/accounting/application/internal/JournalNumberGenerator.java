package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.domain.rules.JournalNumberRules;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;

/**
 * Generates unique journal entry numbers in JE-YYYY-NNNNN format.
 *
 * WHY NOT SELECT COUNT(*) + 1?
 * The original implementation uses SELECT COUNT(*) + 1. Under concurrent load, two
 * requests in the same millisecond both read the same count and produce the same
 * sequence number, crashing one transaction with a UNIQUE constraint violation.
 *
 * FIX: Use a dedicated sequences table with SELECT … FOR UPDATE.
 * The FOR UPDATE acquires a row-level lock. The second concurrent request will
 * block until the first transaction commits, guaranteeing strictly incrementing
 * sequence numbers with no gaps and no duplicates.
 *
 * NUMBERS THAT ARE NOT USED ARE GIVEN BACK (audit section 2).
 * The counter used to be taken in a transaction of its own ({@code REQUIRES_NEW}), so it was committed even when the
 * journal was then refused (unbalanced, a locked period, a failed post) and every refusal left a hole in the numbering.
 * It now joins the transaction that makes the journal: if the journal is rolled back, so is the counter. The price is
 * that the counter row stays locked until that transaction ends, so two journals for the same company and year are made
 * one after the other. Journal posting transactions are short, so this is a small cost for numbers with no gaps.
 *
 * The number belongs to the year of the journal's own date, not the year it was keyed in.
 *
 * REQUIRES migration V74__journal_sequences.sql.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JournalNumberGenerator {

    private final AccountingClock acctClock;
    private final JdbcTemplate jdbc;

    /** For a journal dated today. Prefer {@link #next(TenantId, LocalDate)}. */
    @Transactional(propagation = Propagation.REQUIRED)
    public String next(TenantId tenantId) {
        return next(tenantId, acctClock.today(tenantId));
    }

    // Format: JE-2026-00001
    @Transactional(propagation = Propagation.REQUIRED)
    public String next(TenantId tenantId, LocalDate entryDate) {
        int year = JournalNumberRules.yearOf(entryDate);

        // FIX: was tenantId.getValue().toString() — bound as a plain
        // String, which Postgres rejected against the uuid-typed
        // tenant_id column ("column tenant_id is of type uuid but
        // expression is of type character varying"). Pass the raw UUID
        // directly instead, matching every other JDBC call in this
        // codebase (jdbc.update(..., tenantId.getValue(), ...), never
        // .toString()'d). ON CONFLICT ... DO NOTHING means this INSERT
        // only actually runs the first time a given tenant+year needs a
        // sequence row — likely why this sat latent until now.

        // Upsert the sequence row if it doesn't exist yet
        jdbc.update("""
            INSERT INTO acc_journal_sequences (tenant_id, year, last_seq)
            VALUES (?, ?, 0)
            ON CONFLICT (tenant_id, year) DO NOTHING
            """, tenantId.getValue(), year);

        // Atomic increment with row-level lock — no race condition possible
        Integer seq = jdbc.queryForObject("""
            UPDATE acc_journal_sequences
            SET last_seq = last_seq + 1
            WHERE tenant_id = ? AND year = ?
            RETURNING last_seq
            """, Integer.class, tenantId.getValue(), year);

        String number = JournalNumberRules.format(year, seq != null ? seq : 1);
        log.debug("Generated journal number={} tenant={}", number, tenantId);
        return number;
    }
}