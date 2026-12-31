package za.co.handyflow.platform.legalpractice.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import za.co.handyflow.platform.shared.TenantId;

import java.util.UUID;

/**
 * How a firm's ledger follows its invoices.
 * <ul>
 *   <li>{@code OLD}: income when an invoice is paid. Wrong, and only for firms that have not chosen yet.</li>
 *   <li>{@code ISSUE}: debtors, income and VAT when an invoice is issued; bank against debtors when it is paid.</li>
 *   <li>{@code NONE}: nothing is posted. What a firm that was switched on goes back to; it can never go back to OLD.</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class LpPostingSettings {

    public static final String OLD = "OLD", ISSUE = "ISSUE", NONE = "NONE";

    public record Current(String rule, UUID businessBankAccountId) {}

    private final JdbcTemplate jdbc;

    public Current of(TenantId firm) {
        return jdbc.query("SELECT rule, business_bank_account_id FROM lp_posting_changes WHERE tenant_id = ? ORDER BY changed_at DESC LIMIT 1",
                rs -> rs.next() ? new Current(rs.getString(1), rs.getObject(2, UUID.class)) : new Current(OLD, null), firm.getValue());
    }

    void change(TenantId firm, String rule, UUID businessBankAccountId, UUID by, String byName) {
        jdbc.update("INSERT INTO lp_posting_changes (tenant_id, rule, business_bank_account_id, changed_by, changed_by_name) VALUES (?, ?, ?, ?, ?)", firm.getValue(), rule, businessBankAccountId, by, byName);
    }
}
