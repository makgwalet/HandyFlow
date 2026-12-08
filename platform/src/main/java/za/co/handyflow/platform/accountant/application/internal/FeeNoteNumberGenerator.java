package za.co.handyflow.platform.accountant.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;

/**
 * Fee note numbers in FN-YYYY-NNNNN format, where YYYY is the year of the invoice date.
 * The counter row is locked inside the caller's transaction, so a fee note that fails to save gives its number back:
 * no gaps, and two requests at once cannot get the same number (the second waits for the first to commit).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class FeeNoteNumberGenerator {

    private final JdbcTemplate jdbc;

    /** Generates: FN-2026-00001. Must be called inside the transaction that saves the fee note. */
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public String next(TenantId tenantId, LocalDate invoiceDate) {
        int year = invoiceDate.getYear();

        jdbc.update("""
            INSERT INTO acc_fee_note_sequences (tenant_id, year, last_seq)
            VALUES (?, ?, 0)
            ON CONFLICT (tenant_id, year) DO NOTHING
            """, tenantId.getValue(), year);

        Integer seq = jdbc.queryForObject("""
            UPDATE acc_fee_note_sequences
            SET last_seq = last_seq + 1
            WHERE tenant_id = ? AND year = ?
            RETURNING last_seq
            """, Integer.class, tenantId.getValue(), year);

        String number = format(year, seq != null ? seq : 1);
        log.debug("Generated fee note number={} tenant={}", number, tenantId);
        return number;
    }

    static String format(int year, int seq) {
        return String.format("FN-%d-%05d", year, seq);
    }
}
