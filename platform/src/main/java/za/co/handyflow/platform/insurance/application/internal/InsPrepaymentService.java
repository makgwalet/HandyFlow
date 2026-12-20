package za.co.handyflow.platform.insurance.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.application.AccountingFacade;
import za.co.handyflow.platform.accounting.application.PostingKeys;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest;
import za.co.handyflow.platform.accounting.dto.CreateJournalEntryRequest.JournalLineRequest;
import za.co.handyflow.platform.accounting.dto.JournalEntryResponse;
import za.co.handyflow.platform.insurance.domain.model.PostingRules;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Moves each month's part of a prepaid premium from the prepaid account to expense. Run by the nightly sweep: every part whose
 * date has come and that is not yet in Accounts is posted, once (a failed one is tried again the next night). Each part is its
 * own transaction so one failure never stops the others.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class InsPrepaymentService {

    public record Due(UUID id, UUID tenantId, LocalDate month, LocalDate date, BigDecimal amount, String policyNumber, String insurer) {}

    private final JdbcTemplate jdbc;
    private final AccountingFacade accounting;

    /** Parts due today or earlier, for payments that are in Accounts and for companies that still have spreading switched on. */
    @Transactional(readOnly = true)
    public List<Due> due(LocalDate today) {
        return jdbc.query("""
                SELECT r.id, r.tenant_id, r.release_month, r.release_date, r.amount, p.policy_number, p.insurer_name
                FROM ins_premium_releases r
                JOIN ins_premium_instalments i ON i.id = r.instalment_id AND i.posting_status = 'POSTED'
                JOIN ins_policies p ON p.id = i.policy_id
                JOIN ins_settings s ON s.tenant_id = r.tenant_id AND s.post_to_accounts AND s.spread_premiums
                WHERE r.status IN ('PENDING', 'FAILED') AND r.release_date <= ?
                ORDER BY r.release_date, r.id LIMIT 2000
                """, (rs, n) -> new Due(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, LocalDate.class), rs.getObject(4, LocalDate.class), rs.getBigDecimal(5), rs.getString(6), rs.getString(7)), today);
    }

    private void mark(UUID id, String status, String number, String note) {
        jdbc.update("UPDATE ins_premium_releases SET status = ?, journal_number = ?, note = ?, posted_at = CASE WHEN ? = 'POSTED' THEN now() ELSE NULL END WHERE id = ?",
                status, number, note == null ? null : note.length() > 500 ? note.substring(0, 500) : note, status, id);
    }

    /** @return true when the part is now in Accounts */
    @Transactional
    public boolean release(Due d) {
        TenantId t = TenantId.of(d.tenantId());
        try {
            InsPostingService.Config c = jdbc.query("SELECT expense_account_id, prepaid_account_id FROM ins_settings WHERE tenant_id = ?",
                    rs -> rs.next() ? new InsPostingService.Config(true, rs.getObject(1, UUID.class), null, true, rs.getObject(2, UUID.class)) : null, d.tenantId());
            if (c == null || c.expenseAccountId() == null || c.prepaidAccountId() == null) { mark(d.id(), "FAILED", null, "The expense or prepaid account is not set in Settings"); return false; }
            String description = "Insurance premium " + d.policyNumber() + (d.insurer() == null ? "" : " (" + d.insurer().trim() + ")") + ", " + d.month().getMonth() + " " + d.month().getYear();
            CreateJournalEntryRequest req = new CreateJournalEntryRequest(d.date(), description, d.policyNumber(), "MANUAL", List.of(
                    new JournalLineRequest(c.expenseAccountId(), description, d.amount(), null),
                    new JournalLineRequest(c.prepaidAccountId(), description, null, d.amount())));
            JournalEntryResponse j = accounting.postOnceOrRecord(t, PostingKeys.of("insurance", "premium-release", d.id()), req);
            boolean posted = PostingRules.POSTED.equals(PostingRules.statusOf(j.status()));
            mark(d.id(), posted ? "POSTED" : "PENDING", j.entryNumber(), posted ? null : "Journal " + j.entryNumber() + " is made but not posted yet. Post it in Accounting.");
            return posted;
        } catch (RuntimeException e) {
            log.warn("[Insurance] Could not release prepaid premium {} for tenant {}: {}", d.id(), d.tenantId(), e.getMessage());
            mark(d.id(), "FAILED", null, "Could not post to Accounts: " + (e.getMessage() == null ? "unknown problem" : e.getMessage()));
            return false;
        }
    }
}
