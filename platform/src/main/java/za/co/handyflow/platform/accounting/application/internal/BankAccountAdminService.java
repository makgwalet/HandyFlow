package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.domain.model.AccBankAccount;
import za.co.handyflow.platform.accounting.domain.repository.AccBankAccountRepository;
import za.co.handyflow.platform.accounting.domain.rules.BankAccountRules;
import za.co.handyflow.platform.accounting.dto.BankAccountResponse;
import za.co.handyflow.platform.accounting.dto.UpdateBankAccountRequest;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Correct and close bank accounts. The decisions are {@link BankAccountRules}; this loads the facts and writes the result. */
@Slf4j
@Service
@RequiredArgsConstructor
public class BankAccountAdminService {

    static final String UNRECONCILED = """
            SELECT COUNT(*) FROM acc_bank_transactions
             WHERE tenant_id = ? AND bank_account_id = ? AND reconciled = false""";

    /** Opening balance plus every posted debit less credit on the bank account's ledger account (a debit-normal asset). */
    static final String LEDGER_BALANCE = """
            SELECT COALESCE((SELECT a.opening_balance FROM acc_accounts a WHERE a.tenant_id = ? AND a.id = ?), 0)
                 + COALESCE((SELECT SUM(l.debit_amount - l.credit_amount)
                               FROM acc_journal_lines l
                               JOIN acc_journal_entries e ON e.id = l.journal_entry_id
                              WHERE e.tenant_id = ? AND l.account_id = ?
                                AND e.status IN ('POSTED', 'REVERSED') AND e.deleted_at IS NULL), 0)""";

    private final AccBankAccountRepository bankAccounts;
    private final JdbcTemplate jdbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.audittrail.application.AuditTrailFacade auditTrail;

    /** Every bank account of the company, closed ones last. */
    @Transactional(readOnly = true)
    public List<BankAccountResponse> listIncludingClosed(TenantId tenantId) {
        return bankAccounts.findAllIncludingClosed(tenantId).stream().map(BankAccountAdminService::toResponse).toList();
    }

    @Transactional
    public BankAccountResponse update(TenantId tenantId, UUID id, UpdateBankAccountRequest req) {
        AccBankAccount b = load(tenantId, id);
        String problem = BankAccountRules.editProblem(req.bankName(), req.accountName(), req.accountNumber(), req.branchCode(), req.accountType());
        if (problem != null) throw new IllegalArgumentException(problem);
        Map<String, Object> before = snapshot(b);
        b.editDetails(req.bankName().trim(), req.accountName().trim(), req.accountNumber().trim(),
                req.branchCode() == null || req.branchCode().isBlank() ? null : req.branchCode().trim(), req.accountType());
        bankAccounts.save(b);
        record(tenantId, "BANK_ACCOUNT_EDITED", id, before, snapshot(b));
        return toResponse(b);
    }

    @Transactional
    public BankAccountResponse close(TenantId tenantId, UUID id) {
        AccBankAccount b = load(tenantId, id);
        Long unreconciled = jdbc.queryForObject(UNRECONCILED, Long.class, tenantId.getValue(), id);
        java.math.BigDecimal ledger = b.getAccountId() == null ? null : jdbc.queryForObject(LEDGER_BALANCE, java.math.BigDecimal.class,
                tenantId.getValue(), b.getAccountId(), tenantId.getValue(), b.getAccountId());
        String problem = BankAccountRules.closeProblem(b.isActive(), unreconciled == null ? 0 : unreconciled, b.getCurrentBalance(), ledger);
        if (problem != null) throw new IllegalStateException(problem);
        b.setActive(false);
        bankAccounts.save(b);
        record(tenantId, "BANK_ACCOUNT_CLOSED", id, Map.of("active", true), Map.of("active", false));
        log.info("Closed bank account={} tenant={}", id, tenantId);
        return toResponse(b);
    }

    @Transactional
    public BankAccountResponse reopen(TenantId tenantId, UUID id) {
        AccBankAccount b = load(tenantId, id);
        String problem = BankAccountRules.reopenProblem(b.isActive());
        if (problem != null) throw new IllegalStateException(problem);
        b.setActive(true);
        bankAccounts.save(b);
        record(tenantId, "BANK_ACCOUNT_REOPENED", id, Map.of("active", false), Map.of("active", true));
        return toResponse(b);
    }

    private AccBankAccount load(TenantId tenantId, UUID id) {
        return bankAccounts.findActiveById(tenantId, id).orElseThrow(() -> new ResourceNotFoundException("BankAccount", id.toString()));
    }

    private static Map<String, Object> snapshot(AccBankAccount b) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("bankName", b.getBankName());
        m.put("accountName", b.getAccountName());
        m.put("accountNumber", b.getAccountNumber());
        m.put("branchCode", b.getBranchCode());
        m.put("accountType", b.getAccountType());
        return m;
    }

    private void record(TenantId tenantId, String action, UUID id, Map<String, ?> before, Map<String, ?> after) {
        if (auditTrail != null) auditTrail.record(tenantId, action, "BANK_ACCOUNT", id, before, after);
    }

    private static BankAccountResponse toResponse(AccBankAccount b) {
        return new BankAccountResponse(b.getId(), b.getBankName(), b.getAccountName(), b.getAccountNumber(), b.getBranchCode(),
                b.getAccountType(), b.getCurrency(), b.getCurrentBalance(), b.isActive(), b.getAccountId(), b.getLowBalanceThreshold());
    }
}
