package za.co.handyflow.platform.insurancebrokerage.application.internal;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules;
import za.co.handyflow.platform.insurancebrokerage.domain.rules.InsBrokRules.Split;
import za.co.handyflow.platform.shared.ResourceNotFoundException;
import za.co.handyflow.platform.shared.TenantId;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Sharing a policy's commission between advisers. A split only changes who the income report credits in its "by adviser" view: nothing is posted,
 * nobody is paid, no invoice changes. A policy with no split is credited to its client's adviser. The split in force today is used for every date
 * in a report, so changing it restates past reports; the change history records that it changed.
 */
@Service
@RequiredArgsConstructor
public class InsBrokPolicySplitService {

    private final JdbcTemplate jdbc;
    private final InsBrokAccessService access;
    private final InsBrokHistoryService history;

    public record Line(UUID adviserUserId, String adviserName, int percent) {}

    /** The split on one policy (empty when none). Limited to policies of clients the caller may see. */
    @Transactional(readOnly = true)
    public List<Line> get(TenantId tenantId, UUID policyId) {
        requirePolicy(tenantId, policyId);
        List<Line> out = new ArrayList<>();
        jdbc.query("SELECT s.adviser_user_id, s.percent, TRIM(CONCAT(u.first_name, ' ', u.last_name)) AS name FROM insbrok_policy_splits s "
                        + "LEFT JOIN users u ON u.id = s.adviser_user_id AND u.tenant_id = s.tenant_id WHERE s.tenant_id = ? AND s.policy_id = ? ORDER BY s.percent DESC, s.created_at",
                rs -> { out.add(new Line((UUID) rs.getObject("adviser_user_id"), rs.getString("name"), rs.getInt("percent"))); }, tenantId.getValue(), policyId);
        return out;
    }

    /** Replaces the split on a policy. An empty list removes it. Every adviser must be a user of this company. */
    @Transactional
    public List<Line> set(TenantId tenantId, UUID policyId, List<Split> shares) {
        requirePolicy(tenantId, policyId);
        List<Split> wanted = shares == null ? List.of() : shares;
        String problem = InsBrokRules.splitProblem(wanted);
        if (problem != null) throw new IllegalArgumentException(problem);
        for (Split s : wanted) {
            Integer n = jdbc.queryForObject("SELECT count(*) FROM users WHERE id = ? AND tenant_id = ?", Integer.class, s.adviserUserId(), tenantId.getValue());
            if (n == null || n == 0) throw new IllegalArgumentException("Every adviser must be a user of this company.");
        }
        UUID by = InsBrokAccessService.currentUser();
        jdbc.update("DELETE FROM insbrok_policy_splits WHERE tenant_id = ? AND policy_id = ?", tenantId.getValue(), policyId);
        for (Split s : wanted) {
            jdbc.update("INSERT INTO insbrok_policy_splits (id, tenant_id, policy_id, adviser_user_id, percent, created_by) VALUES (?, ?, ?, ?, ?, ?)",
                    UUID.randomUUID(), tenantId.getValue(), policyId, s.adviserUserId(), s.percent(), by);
        }
        history.record(tenantId, "POLICY", policyId, "SPLIT_CHANGED", wanted.isEmpty() ? "Adviser split removed"
                : "Adviser split set: " + wanted.stream().map(s -> String.valueOf(s.percent())).collect(java.util.stream.Collectors.joining("/")) + " between " + wanted.size() + " advisers");
        return get(tenantId, policyId);
    }

    /** A renewal term keeps its predecessor's split, so renewing does not quietly move the income to the client's adviser. */
    @Transactional
    public void copy(TenantId tenantId, UUID fromPolicyId, UUID toPolicyId) {
        jdbc.update("INSERT INTO insbrok_policy_splits (id, tenant_id, policy_id, adviser_user_id, percent, created_by) "
                        + "SELECT gen_random_uuid(), tenant_id, ?, adviser_user_id, percent, created_by FROM insbrok_policy_splits WHERE tenant_id = ? AND policy_id = ?",
                toPolicyId, tenantId.getValue(), fromPolicyId);
    }

    /** Every split in this company, by policy, for the income report. */
    @Transactional(readOnly = true)
    public Map<UUID, List<Split>> allByPolicy(TenantId tenantId) {
        Map<UUID, List<Split>> m = new HashMap<>();
        jdbc.query("SELECT policy_id, adviser_user_id, percent FROM insbrok_policy_splits WHERE tenant_id = ? ORDER BY created_at, id",
                rs -> { m.computeIfAbsent((UUID) rs.getObject("policy_id"), k -> new ArrayList<>()).add(new Split((UUID) rs.getObject("adviser_user_id"), rs.getInt("percent"))); },
                tenantId.getValue());
        return m;
    }

    private void requirePolicy(TenantId tenantId, UUID policyId) {
        List<UUID> clients = jdbc.queryForList("SELECT client_id FROM insbrok_policies WHERE tenant_id = ? AND id = ?", UUID.class, tenantId.getValue(), policyId);
        if (clients.isEmpty()) throw new ResourceNotFoundException("InsBrokPolicy", String.valueOf(policyId));
        access.requireClient(tenantId, clients.get(0));
    }
}
