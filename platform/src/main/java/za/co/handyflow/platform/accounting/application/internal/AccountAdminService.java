package za.co.handyflow.platform.accounting.application.internal;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.accounting.domain.model.AccAccount;
import za.co.handyflow.platform.accounting.domain.repository.AccAccountRepository;
import za.co.handyflow.platform.accounting.domain.rules.AccountRules;
import za.co.handyflow.platform.accounting.domain.rules.AggregateRules.Sums;
import za.co.handyflow.platform.accounting.dto.AccountBalanceResponse;
import za.co.handyflow.platform.accounting.dto.AccountResponse;
import za.co.handyflow.platform.accounting.dto.UpdateAccountRequest;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Edit, switch off and switch on accounts of the chart, and read them with their balances (audit sections 3 and 5). The
 * decisions are {@link AccountRules}; this loads the facts and writes the result.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountAdminService {

    static final String LINE_COUNTS = """
            SELECT COUNT(*) AS lines, COUNT(*) FILTER (WHERE e.status = 'DRAFT') AS drafts
              FROM acc_journal_lines l
              JOIN acc_journal_entries e ON e.id = l.journal_entry_id
             WHERE e.tenant_id = ? AND l.account_id = ? AND e.deleted_at IS NULL""";

    static final String ON_BANK_ACCOUNT = """
            SELECT COUNT(*) FROM acc_bank_accounts
             WHERE tenant_id = ? AND account_id = ? AND active = true AND deleted_at IS NULL""";

    /** The end of time, so "all postings" can be bound as a date. */
    private static final LocalDate FOREVER = LocalDate.of(9999, 12, 31);

    private final AccAccountRepository accounts;
    private final LedgerAggregates aggregates;
    private final JdbcTemplate jdbc;
    private final AccountingClock clock;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private za.co.handyflow.platform.audittrail.application.AuditTrailFacade auditTrail;

    private record LineCounts(int lines, int drafts) {}

    private LineCounts lineCounts(TenantId tenantId, UUID accountId) {
        return jdbc.queryForObject(LINE_COUNTS, (rs, n) -> new LineCounts(rs.getInt(1), rs.getInt(2)), tenantId.getValue(), accountId);
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** Every account, switched off ones too, with the debits and credits posted up to {@code asAt} (today when null). */
    @Transactional(readOnly = true)
    public List<AccountBalanceResponse> balances(TenantId tenantId, LocalDate asAt) {
        LocalDate to = asAt != null ? asAt : clock.today(tenantId);
        Map<UUID, Sums> sums = aggregates.sumsByAccount(tenantId.getValue(), LedgerAggregates.BEGINNING, to);
        return accounts.findAllIncludingInactive(tenantId).stream().map(a -> {
            Sums s = sums.get(a.getId());
            BigDecimal debit = s == null ? BigDecimal.ZERO : nz(s.debit());
            BigDecimal credit = s == null ? BigDecimal.ZERO : nz(s.credit());
            return new AccountBalanceResponse(a.getId(), a.getAccountCode(), a.getAccountName(), a.getAccountType(),
                    a.getAccountSubtype(), a.isSystem(), a.isActive(), nz(a.getOpeningBalance()), debit, credit,
                    nz(a.getOpeningBalance()).add(debit).subtract(credit), a.getDescription());
        }).toList();
    }

    @Transactional
    public AccountResponse update(TenantId tenantId, UUID id, UpdateAccountRequest req) {
        AccAccount a = accounts.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Account", id.toString()));
        String code = AccountRules.normaliseCode(req.accountCode());
        boolean taken = code != null && accounts.findByTenantAndCode(tenantId, code).map(o -> !o.getId().equals(id)).orElse(false);
        LineCounts counts = lineCounts(tenantId, id);
        String problem = AccountRules.editProblem(
                new AccountRules.Current(a.isSystem(), a.getAccountCode(), a.getAccountType(), counts.lines() > 0, a.getOpeningBalance()),
                req.accountCode(), req.accountName(), req.accountType(), taken);
        if (problem != null) throw new IllegalArgumentException(problem);

        Map<String, Object> before = snapshot(a);
        a.edit(code, req.accountName().trim(), req.accountType(),
                blankToNull(req.accountSubtype()), blankToNull(req.description()));
        accounts.save(a);
        record(tenantId, "ACCOUNT_EDITED", id, before, snapshot(a));
        log.info("Edited account={} code={} tenant={}", id, code, tenantId);
        return toResponse(a);
    }

    @Transactional
    public AccountResponse deactivate(TenantId tenantId, UUID id) {
        AccAccount a = accounts.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Account", id.toString()));
        Sums all = aggregates.sumsByAccount(tenantId.getValue(), LedgerAggregates.BEGINNING, FOREVER).get(a.getId());
        BigDecimal balance = nz(a.getOpeningBalance())
                .add(all == null ? BigDecimal.ZERO : nz(all.debit())).subtract(all == null ? BigDecimal.ZERO : nz(all.credit()));
        boolean onBank = jdbc.queryForObject(ON_BANK_ACCOUNT, Integer.class, tenantId.getValue(), id) > 0;
        String problem = AccountRules.deactivateProblem(a.isSystem(), a.isActive(), balance, lineCounts(tenantId, id).drafts(), onBank);
        if (problem != null) throw new IllegalStateException(problem);
        a.setActive(false);
        accounts.save(a);
        record(tenantId, "ACCOUNT_DEACTIVATED", id, Map.of("active", true), Map.of("active", false));
        return toResponse(a);
    }

    @Transactional
    public AccountResponse activate(TenantId tenantId, UUID id) {
        AccAccount a = accounts.findByTenantAndId(tenantId, id)
                .orElseThrow(() -> new ResourceNotFoundException("Account", id.toString()));
        String problem = AccountRules.activateProblem(a.isActive());
        if (problem != null) throw new IllegalStateException(problem);
        a.setActive(true);
        accounts.save(a);
        record(tenantId, "ACCOUNT_ACTIVATED", id, Map.of("active", false), Map.of("active", true));
        return toResponse(a);
    }

    private static String blankToNull(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static Map<String, Object> snapshot(AccAccount a) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("code", a.getAccountCode());
        m.put("name", a.getAccountName());
        m.put("type", a.getAccountType());
        m.put("subtype", a.getAccountSubtype());
        m.put("description", a.getDescription());
        return m;
    }

    private void record(TenantId tenantId, String action, UUID id, Map<String, ?> before, Map<String, ?> after) {
        if (auditTrail != null) auditTrail.record(tenantId, action, "ACCOUNT", id, before, after);
    }

    private AccountResponse toResponse(AccAccount a) {
        return new AccountResponse(a.getId(), a.getAccountCode(), a.getAccountName(), a.getAccountType(),
                a.getAccountSubtype(), a.isSystem(), a.getOpeningBalance(), a.getDescription());
    }
}
