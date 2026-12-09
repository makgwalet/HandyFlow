package za.co.handyflow.platform.collectionsagency.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyAllocationRules.*;
import za.co.handyflow.platform.shared.TenantId;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** Spreads accounts that have no collector over the collectors by workload. Only ever fills an empty assignment; it never moves an account. */
@Service
@RequiredArgsConstructor
public class CollAgencyAllocationService {

    static final int MAX_ACCOUNTS = 1000;
    private static final String OPEN = "a.status NOT IN ('RECOVERED', 'RETURNED_TO_CLIENT', 'WRITTEN_OFF', 'CLOSED')";

    private final JdbcTemplate jdbc;

    public record Row(UUID accountId, String debtorName, String accountReference, java.math.BigDecimal balance, UUID collectorId, String collectorName) {}
    public record CollectorLoad(UUID id, String name, int openAccounts, java.math.BigDecimal openBalance, boolean eligible) {}
    public record Preview(List<Row> rows, List<CollectorLoad> collectors, int unassigned, boolean truncated, String problem) {}

    @Transactional(readOnly = true)
    public Preview preview(TenantId tenantId, LocalDate today) {
        Plan p = plan(tenantId, today);
        Map<UUID, String> names = p.collectors.stream().collect(Collectors.toMap(Collector::id, c -> c.name() == null ? "" : c.name()));
        Map<UUID, Proposal> byAccount = p.result.proposals().stream().collect(Collectors.toMap(Proposal::accountId, x -> x));
        List<Row> rows = p.accounts.stream().map(a -> {
            Proposal pr = byAccount.get(a.id());
            return new Row(a.id(), a.name(), a.ref(), a.balance(), pr == null ? null : pr.collectorId(), pr == null ? null : names.get(pr.collectorId()));
        }).toList();
        List<CollectorLoad> loads = p.collectors.stream().map(c -> new CollectorLoad(c.id(), c.name(), c.openAccounts(), c.openBalance(), CollAgencyAllocationRules.eligible(c, today))).toList();
        return new Preview(rows, loads, p.total, p.total > p.accounts.size(), p.result.problem());
    }

    /** Recomputes from the current state, then fills only accounts that are still empty. Returns how many were assigned. */
    @Transactional
    public int apply(TenantId tenantId, LocalDate today) {
        Plan p = plan(tenantId, today);
        int done = 0;
        for (Proposal pr : p.result.proposals()) {
            done += jdbc.update("UPDATE collagency_debtor_accounts a SET assigned_collector_id = ?, updated_at = now() WHERE a.id = ? AND a.tenant_id = ? AND a.assigned_collector_id IS NULL AND a.deleted_at IS NULL AND " + OPEN,
                    pr.collectorId(), pr.accountId(), tenantId.getValue());
        }
        return done;
    }

    private record Acc(UUID id, String name, String ref, java.math.BigDecimal balance) {}
    private record Plan(List<Collector> collectors, List<Acc> accounts, int total, Result result) {}

    private Plan plan(TenantId tenantId, LocalDate today) {
        List<Collector> collectors = jdbc.query(
                "SELECT c.id, c.full_name, c.registration_expiry_date, "
                        + "(SELECT count(*) FROM collagency_debtor_accounts a WHERE a.assigned_collector_id = c.id AND a.tenant_id = c.tenant_id AND a.deleted_at IS NULL AND " + OPEN + ") AS n, "
                        + "(SELECT COALESCE(sum(a.current_balance), 0) FROM collagency_debtor_accounts a WHERE a.assigned_collector_id = c.id AND a.tenant_id = c.tenant_id AND a.deleted_at IS NULL AND " + OPEN + ") AS bal "
                        + "FROM collagency_collectors c WHERE c.tenant_id = ? AND c.deleted_at IS NULL AND c.active = TRUE ORDER BY c.full_name",
                (rs, i) -> { java.sql.Date e = rs.getDate(3); return new Collector(rs.getObject(1, UUID.class), rs.getString(2), rs.getInt(4), rs.getBigDecimal(5), e == null ? null : e.toLocalDate()); },
                tenantId.getValue());
        List<Acc> all = jdbc.query(
                "SELECT a.id, a.debtor_name, a.account_reference, a.current_balance FROM collagency_debtor_accounts a WHERE a.tenant_id = ? AND a.deleted_at IS NULL AND a.assigned_collector_id IS NULL AND a.current_balance > 0 AND " + OPEN + " ORDER BY a.current_balance DESC, a.id",
                (rs, i) -> new Acc(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4)), tenantId.getValue());
        List<Acc> capped = all.stream().limit(MAX_ACCOUNTS).toList();
        Result r = CollAgencyAllocationRules.propose(collectors, capped.stream().map(a -> new Unassigned(a.id(), a.balance())).toList(), today);
        return new Plan(collectors, capped, all.size(), r);
    }
}
