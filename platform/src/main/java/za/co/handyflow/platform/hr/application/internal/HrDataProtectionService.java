package za.co.handyflow.platform.hr.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import za.co.handyflow.platform.hr.domain.model.DataProtectionRules;
import za.co.handyflow.platform.hr.domain.model.DataProtectionRules.Target;
import za.co.handyflow.platform.hr.domain.model.HrEmployee;
import za.co.handyflow.platform.hr.dto.DataProtectionDtos;
import za.co.handyflow.platform.shared.EncryptedStringConverter;
import za.co.handyflow.platform.shared.TenantSession;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Encrypts the HR values that were saved before encryption was switched on. Run by a platform administrator, never by itself.
 * It can be run again safely: it only touches values that are not yet encrypted, in small batches, and reports counts only (never a value).
 * Issued tax certificates are never edited, so the ones already issued stay as they were issued.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HrDataProtectionService {

    private final JdbcTemplate jdbc;
    private final PlatformTransactionManager transactions;

    public DataProtectionDtos.Status status() {
        return TenantSession.system("hr-data-protection", () -> new DataProtectionDtos.Status(columnStatus(),
                count("SELECT COUNT(*) FROM hr_employees WHERE id_number IS NOT NULL AND id_number_hash IS NULL AND deleted_at IS NULL")));
    }

    /** Encrypts up to {@code batch} values per column per round, for at most {@code maxRounds} rounds. {@code more} says whether anything is left. */
    public DataProtectionDtos.Result encryptExisting(int batch, int maxRounds) {
        int size = Math.max(1, Math.min(batch, 1000));
        int rounds = Math.max(1, Math.min(maxRounds, 100));
        return TenantSession.system("hr-data-protection", () -> {
            List<DataProtectionDtos.ColumnStatus> before = columnStatus();
            long encrypted = 0, cleared = 0, hashed = 0, changes = 0;
            TransactionTemplate tx = new TransactionTemplate(transactions);
            for (int round = 0; round < rounds; round++) {
                long done = 0;
                for (Target t : DataProtectionRules.TARGETS) {
                    if (!t.editable()) continue;
                    long[] r = tx.execute(s -> oneColumn(t, size));
                    encrypted += r[0]; cleared += r[1]; done += r[0] + r[1];
                }
                long h = tx.execute(s -> hashIds(size));
                long c = tx.execute(s -> sealChangeRequests(size));
                hashed += h; changes += c; done += h + c;
                if (done == 0) break;
            }
            boolean more = columnStatus().stream().anyMatch(c -> c.editable() && c.plain() > 0)
                    || count("SELECT COUNT(*) FROM hr_employees WHERE id_number IS NOT NULL AND id_number_hash IS NULL AND deleted_at IS NULL") > 0;
            log.info("HR data protection: encrypted={} cleared={} hashed={} changeRequests={} more={}", encrypted, cleared, hashed, changes, more);
            return new DataProtectionDtos.Result(before, encrypted, cleared, hashed, changes, more);
        });
    }

    /** {encrypted, cleared} for one batch of one column. Table and column names come from the fixed list, never from a caller. */
    private long[] oneColumn(Target t, int size) {
        String sql = "SELECT id, " + t.column() + " FROM " + t.table() + " WHERE " + t.column() + " IS NOT NULL AND " + t.column()
                + " NOT LIKE '" + za.co.handyflow.platform.shared.EncryptedValue.PREFIX + "%' ORDER BY id LIMIT ?";
        List<Object[]> rows = jdbc.query(sql, (rs, n) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2)}, size);
        long encrypted = 0, cleared = 0;
        String update = "UPDATE " + t.table() + " SET " + t.column() + " = ? WHERE id = ?";
        for (Object[] row : rows) {
            String stored = (String) row[1];
            if (DataProtectionRules.isBlankLeftover(stored) && t.nullable()) {
                jdbc.update(update, null, row[0]);
                cleared++;
            } else if (DataProtectionRules.needsEncrypting(stored) || DataProtectionRules.isBlankLeftover(stored)) {
                jdbc.update(update, EncryptedStringConverter.encode(stored), row[0]);
                encrypted++;
            }
        }
        return new long[]{encrypted, cleared};
    }

    private long hashIds(int size) {
        List<Object[]> rows = jdbc.query("SELECT id, id_number FROM hr_employees WHERE id_number IS NOT NULL AND id_number_hash IS NULL AND deleted_at IS NULL ORDER BY id LIMIT ?",
                (rs, n) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2)}, size);
        long done = 0;
        for (Object[] row : rows) {
            String hash = EncryptedStringConverter.hash(HrEmployee.ID_HASH_PURPOSE, EncryptedStringConverter.decode((String) row[1]));
            // An ID number that cannot be hashed (only blank space) is cleared so it is not picked up again.
            if (hash == null) jdbc.update("UPDATE hr_employees SET id_number = NULL WHERE id = ?", row[0]);
            else jdbc.update("UPDATE hr_employees SET id_number_hash = ? WHERE id = ?", hash, row[0]);
            done++;
        }
        return done;
    }

    /** Bank change requests keep the account number inside their saved values. Encrypts it where it is still plain. */
    private long sealChangeRequests(int size) {
        List<Object[]> rows = jdbc.query("""
                SELECT id, old_values ->> 'bankAccountNumber', new_values ->> 'bankAccountNumber' FROM hr_employee_changes
                WHERE change_type = 'BANK_DETAILS'
                  AND ((old_values ->> 'bankAccountNumber' IS NOT NULL AND old_values ->> 'bankAccountNumber' NOT LIKE 'enc1:%')
                    OR (new_values ->> 'bankAccountNumber' IS NOT NULL AND new_values ->> 'bankAccountNumber' NOT LIKE 'enc1:%'))
                ORDER BY id LIMIT ?""", (rs, n) -> new Object[]{rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)}, size);
        for (Object[] row : rows) {
            if (DataProtectionRules.needsEncrypting((String) row[1]))
                jdbc.update("UPDATE hr_employee_changes SET old_values = jsonb_set(old_values, '{bankAccountNumber}', to_jsonb(?::text)) WHERE id = ?",
                        EncryptedStringConverter.encode((String) row[1]), row[0]);
            if (DataProtectionRules.needsEncrypting((String) row[2]))
                jdbc.update("UPDATE hr_employee_changes SET new_values = jsonb_set(new_values, '{bankAccountNumber}', to_jsonb(?::text)) WHERE id = ?",
                        EncryptedStringConverter.encode((String) row[2]), row[0]);
        }
        return rows.size();
    }

    private List<DataProtectionDtos.ColumnStatus> columnStatus() {
        List<DataProtectionDtos.ColumnStatus> out = new ArrayList<>();
        for (Target t : DataProtectionRules.TARGETS) {
            long plain = count("SELECT COUNT(*) FROM " + t.table() + " WHERE " + t.column() + " IS NOT NULL AND " + t.column()
                    + " NOT LIKE '" + za.co.handyflow.platform.shared.EncryptedValue.PREFIX + "%'");
            out.add(new DataProtectionDtos.ColumnStatus(t.label(), plain, t.editable()));
        }
        return out;
    }

    private long count(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }
}
